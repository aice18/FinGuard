import json
import unittest

import generate


class GeneratorTest(unittest.TestCase):
    def test_mixed_scenario_generator_is_reproducible(self):
        first = generate.weighted_scenario(__import__("random").Random(42))
        second = generate.weighted_scenario(__import__("random").Random(42))
        self.assertEqual(first, second)

    def test_all_scenarios_produce_required_contract_fields(self):
        for scenario in (
            "normal",
            "velocity",
            "structuring",
            "geo",
            "testing",
            "injection",
        ):
            payload = generate.build_transaction(scenario, 3)
            for field in (
                "transactionId",
                "accountId",
                "amount",
                "currency",
                "merchantId",
                "merchantCategoryCode",
                "country",
                "channel",
                "occurredAt",
            ):
                self.assertIn(field, payload)
            json.dumps(payload)

    def test_percentile_handles_empty_and_sorted_values(self):
        self.assertEqual(generate.percentile([], 0.95), 0.0)
        values = [10.0, 20.0, 30.0, 40.0]
        self.assertEqual(generate.percentile(values, 0.50), 25.0)
        self.assertEqual(generate.percentile(values, 0.95), 38.5)


if __name__ == "__main__":
    unittest.main()
