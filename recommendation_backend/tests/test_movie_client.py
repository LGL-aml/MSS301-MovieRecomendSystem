from app.shared.movie_client import _CACHE, PhimApiClient


def test_phimapi_client_caches_loader_result(monkeypatch) -> None:
    _CACHE.clear()
    calls = {"count": 0}
    client = PhimApiClient()

    def fake_get(path, params=None):
        calls["count"] += 1
        return {"items": [{"slug": "m1", "name": "Movie 1"}]}

    monkeypatch.setattr(client, "_get", fake_get)

    first = client.latest_movies(limit=1)
    second = client.latest_movies(limit=1)

    assert calls["count"] == 1
    assert first[0].movie_id == "m1"
    assert second[0].movie_id == "m1"
    _CACHE.clear()

