from __future__ import annotations

import hashlib
import math
import re
import os
from dataclasses import dataclass
from pathlib import Path

import faiss
import numpy as np
from rank_bm25 import BM25Okapi

EMBED_DIM = 384
MIN_LEXICAL_OVERLAP = 0.08
MIN_DENSE_SIMILARITY = 0.22

_TOKEN_RE = re.compile(r"[a-z0-9_]+")
_STOPWORDS = frozenset(
    {"the", "and", "for", "with", "that", "this", "from", "are", "was", "were", "into", "when", "must", "any", "all"}
)

_semantic_model = None
_semantic_model_name: str | None = None


def semantic_embedding_model_name() -> str:
    return os.getenv("FINGUARD_EMBEDDING_MODEL", "").strip()


def _load_semantic_model() -> object | None:
    global _semantic_model, _semantic_model_name
    model_name = semantic_embedding_model_name()
    if not model_name:
        return None
    if _semantic_model is not None and _semantic_model_name == model_name:
        return _semantic_model
    try:
        from sentence_transformers import SentenceTransformer

        _semantic_model = SentenceTransformer(model_name)
        _semantic_model_name = model_name
        return _semantic_model
    except Exception:
        _semantic_model = None
        _semantic_model_name = None
        return None


@dataclass(frozen=True)
class PolicyChunk:
    policy_id: str
    title: str
    section: str
    text: str


@dataclass(frozen=True)
class RetrievedChunk:
    chunk: PolicyChunk
    score: float
    dense_score: float
    bm25_score: float


def _tokenize(text: str) -> list[str]:
    tokens = _TOKEN_RE.findall(text.lower().replace("-", "_"))
    expanded: list[str] = []
    for tok in tokens:
        if tok in _STOPWORDS or len(tok) < 2:
            continue
        expanded.append(tok)
        if "_" in tok:
            expanded.extend(part for part in tok.split("_") if len(part) >= 2 and part not in _STOPWORDS)
    return expanded


def _embed_text(text: str) -> np.ndarray:
    """Deterministic L2-normalized 384-d semantic/lexical hash projection for FAISS."""
    model = _load_semantic_model()
    if model is not None:
        try:
            vec = np.asarray(model.encode(text, normalize_embeddings=True), dtype=np.float32)
            if vec.ndim == 1 and vec.shape[0] > 0:
                if vec.shape[0] == EMBED_DIM:
                    return vec
                resized = np.zeros(EMBED_DIM, dtype=np.float32)
                usable = min(EMBED_DIM, vec.shape[0])
                resized[:usable] = vec[:usable]
                norm = float(np.linalg.norm(resized))
                return resized / norm if norm > 0 else resized
        except Exception:
            pass
    vec = np.zeros(EMBED_DIM, dtype=np.float32)
    tokens = _tokenize(text)
    if not tokens:
        return vec
    for tok in tokens:
        h = hashlib.blake2b(tok.encode("utf-8"), digest_size=8).digest()
        idx = int.from_bytes(h[:4], "little") % EMBED_DIM
        sign = 1.0 if (h[4] & 1) == 0 else -1.0
        weight = 1.0 + math.log1p(len(tok)) * 0.25
        vec[idx] += sign * weight
        # Character trigrams add fuzzy/morphological matching
        if len(tok) >= 4:
            for i in range(len(tok) - 2):
                tri = tok[i : i + 3]
                th = hashlib.blake2b(tri.encode("utf-8"), digest_size=6).digest()
                tidx = int.from_bytes(th[:4], "little") % EMBED_DIM
                tsign = 1.0 if (th[4] & 1) == 0 else -1.0
                vec[tidx] += tsign * 0.35
    norm = float(np.linalg.norm(vec))
    if norm > 0:
        vec /= norm
    return vec


def load_policy_chunks(policy_dir: Path) -> list[PolicyChunk]:
    chunks: list[PolicyChunk] = []
    for path in sorted(policy_dir.glob("*.md")):
        content = path.read_text(encoding="utf-8")
        lines = content.splitlines()
        title = path.stem
        policy_id_match = re.search(r"(POL-\d{3})", content)
        policy_id = policy_id_match.group(1) if policy_id_match else path.stem[:7].upper()
        for line in lines:
            if line.startswith("# "):
                title = line[2:].strip()
                break

        current_section = "Overview"
        buffer: list[str] = []
        for line in lines:
            if line.startswith("## "):
                body = "\n".join(buffer).strip()
                if body and len(body) > 40:
                    chunks.append(PolicyChunk(policy_id=policy_id, title=title, section=current_section, text=body))
                current_section = line[3:].strip()
                buffer = []
            else:
                buffer.append(line)
        tail = "\n".join(buffer).strip()
        if tail:
            chunks.append(PolicyChunk(policy_id=policy_id, title=title, section=current_section, text=tail))
    return chunks


class HybridPolicyIndex:
    """Hybrid FAISS (IndexFlatIP) + BM25Okapi + Reciprocal Rank Fusion over FinGuard policies."""

    def __init__(self, chunks: list[PolicyChunk]) -> None:
        if not chunks:
            raise ValueError("Policy directory produced zero chunks")
        self.chunks = chunks
        self._tokenized = [_tokenize(f"{c.policy_id} {c.title} {c.section} {c.text}") for c in chunks]
        self._bm25 = BM25Okapi(self._tokenized)

        embeddings = np.vstack([_embed_text(f"{c.policy_id} {c.title} {c.section} {c.text}") for c in chunks])
        self._index = faiss.IndexFlatIP(EMBED_DIM)
        self._index.add(embeddings)

    @classmethod
    def from_directory(cls, policy_dir: Path) -> HybridPolicyIndex:
        return cls(load_policy_chunks(policy_dir))

    def search(self, query: str, top_k: int = 4) -> list[RetrievedChunk]:
        q_tokens = set(_tokenize(query))
        if not q_tokens:
            return []

        q_vec = _embed_text(query).reshape(1, -1)
        dense_scores_raw, dense_indices = self._index.search(q_vec, len(self.chunks))
        dense_by_idx = {
            int(idx): float(score) for idx, score in zip(dense_indices[0], dense_scores_raw[0]) if idx >= 0
        }
        dense_ranks = {int(idx): rank + 1 for rank, idx in enumerate(dense_indices[0]) if idx >= 0}

        bm25_raw = self._bm25.get_scores(list(q_tokens))
        bm25_order = np.argsort(-bm25_raw)
        bm25_ranks = {int(idx): rank + 1 for rank, idx in enumerate(bm25_order)}

        scored: list[RetrievedChunk] = []
        for idx, chunk in enumerate(self.chunks):
            d_score = dense_by_idx.get(idx, 0.0)
            b_score = float(bm25_raw[idx])
            overlap = len(q_tokens.intersection(self._tokenized[idx])) / max(1, len(q_tokens))
            # Combined evidence check prevents pure random hash collisions from passing
            if d_score < MIN_DENSE_SIMILARITY and overlap < MIN_LEXICAL_OVERLAP:
                continue
            if b_score <= 0.0 and d_score < 0.35:
                continue
            rrf = (1.0 / (40 + dense_ranks.get(idx, 999))) + (1.0 / (40 + bm25_ranks.get(idx, 999)))
            # Mild lexical precision bonus for exact code/term matches
            combined = rrf * 20.0 + min(0.35, d_score * 0.5) + min(0.25, overlap * 0.4)
            scored.append(
                RetrievedChunk(
                    chunk=chunk,
                    score=round(combined, 4),
                    dense_score=round(d_score, 4),
                    bm25_score=round(b_score, 4),
                )
            )

        scored.sort(key=lambda item: item.score, reverse=True)
        # Keep top distinct policy documents up to top_k
        deduped: list[RetrievedChunk] = []
        seen_policies: set[str] = set()
        for item in scored:
            if item.chunk.policy_id in seen_policies:
                continue
            deduped.append(item)
            seen_policies.add(item.chunk.policy_id)
            if len(deduped) >= top_k:
                break
        return deduped

    def search_multi(self, subqueries: list[str], top_k: int = 4) -> list[RetrievedChunk]:
        """Decomposed multi-query retrieval: retrieves per rule/signal and fuses by best chunk score."""
        best_by_key: dict[tuple[str, str], RetrievedChunk] = {}
        for q in subqueries:
            if not q.strip():
                continue
            for item in self.search(q, top_k=2):
                key = (item.chunk.policy_id, item.chunk.section)
                prev = best_by_key.get(key)
                if prev is None or item.score > prev.score:
                    best_by_key[key] = item

        by_policy: dict[str, RetrievedChunk] = {}
        for item in best_by_key.values():
            prev = by_policy.get(item.chunk.policy_id)
            if prev is None or item.score > prev.score:
                by_policy[item.chunk.policy_id] = item
        ranked = sorted(by_policy.values(), key=lambda item: item.score, reverse=True)
        return ranked[:top_k]
