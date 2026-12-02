FROM python:3.12-slim

WORKDIR /app

COPY explainer-service/requirements.txt ./requirements.txt
RUN pip install --no-cache-dir -r requirements.txt

COPY explainer-service/app ./app
COPY docs/policies ./policies

ENV POLICY_DIR=/app/policies
EXPOSE 8084

HEALTHCHECK --interval=10s --timeout=5s --start-period=20s --retries=10 \
  CMD python -c "import urllib.request; urllib.request.urlopen('http://127.0.0.1:8084/health')" || exit 1

CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8084"]
