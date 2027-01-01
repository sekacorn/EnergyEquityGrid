import logging
import sys
from pathlib import Path
from fastapi.testclient import TestClient

sys.path.append(str(Path(__file__).resolve().parents[2] / "ai-model"))
import energy_predictor
import llm_service


def test_request_metadata_is_not_logged_or_cached(caplog):
    caplog.set_level(logging.INFO)
    for app, route, payload in [
        (llm_service.app, "/query", {"query": "solar for private community 753"}),
        (energy_predictor.app, "/predict", {"latitude": 33.75319, "longitude": -81.46531,
                                           "population": 3000, "has_grid_access": True,
                                           "energy_type_preference": "solar"}),
    ]:
        client = TestClient(app)
        result = client.post(route, json=payload)
        assert result.status_code == 200
        assert result.headers["cache-control"] == "no-store"
        failure = client.post(route, json={"query": ["private location"], "latitude": "private location"})
        assert failure.status_code == 422
        assert "private location" not in failure.text
    assert "private community" not in caplog.text
    assert "33.75319" not in caplog.text
    assert "81.46531" not in caplog.text
