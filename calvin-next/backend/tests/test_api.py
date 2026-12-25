from fastapi.testclient import TestClient

from app import main


client = TestClient(main.app)


def test_health_reports_configured_engine():
    response = client.get("/health")
    assert response.status_code == 200
    assert response.json()["service"] == "Calvin Next API"
    assert response.json()["provider"] == main.PROVIDER


def test_models_lists_only_configured_model():
    response = client.get("/v1/models")
    assert response.status_code == 200
    assert response.json()["data"][0]["id"] == main.MODEL


def test_chat_requires_user_message():
    response = client.post("/v1/chat/completions", json={
        "messages": [{"role": "assistant", "content": "Hello"}]
    })
    assert response.status_code == 422


def test_chat_routes_to_configured_model(monkeypatch):
    async def fake_ollama(messages, temperature, max_tokens):
        assert messages[-1]["content"] == "Hello Calvin"
        assert temperature == 0.7
        assert max_tokens == 1024
        return "Hello. I am Calvin."

    monkeypatch.setattr(main, "PROVIDER", "ollama")
    monkeypatch.setattr(main, "call_ollama", fake_ollama)
    response = client.post("/v1/chat/completions", json={
        "messages": [{"role": "user", "content": "Hello Calvin"}]
    })
    assert response.status_code == 200
    payload = response.json()
    assert payload["choices"][0]["message"]["content"] == "Hello. I am Calvin."


def test_unknown_model_is_rejected():
    response = client.post("/v1/chat/completions", json={
        "model": "not-configured",
        "messages": [{"role": "user", "content": "Hi"}]
    })
    assert response.status_code == 400


def test_video_generation_fails_clearly_when_provider_unconfigured(monkeypatch):
    monkeypatch.setattr(main, "VIDEO_CREATE_URL", "")
    response = client.post("/v1/videos/generations", json={"prompt": "A cinematic sunrise"})
    assert response.status_code == 503
    assert "not configured" in response.json()["detail"].lower()


def test_story_generation_returns_model_output(monkeypatch):
    async def fake_ollama(messages, temperature, max_tokens):
        assert "story studio" in messages[0]["content"].lower()
        assert messages[-1]["content"] == "A lost astronaut finds a garden."
        return "The stars bloomed above the silent planet."

    monkeypatch.setattr(main, "PROVIDER", "ollama")
    monkeypatch.setattr(main, "call_ollama", fake_ollama)
    response = client.post("/v1/stories/generate", json={
        "premise": "A lost astronaut finds a garden.",
        "genre": "science fiction",
        "format": "short_story"
    })
    assert response.status_code == 200
    assert "stars bloomed" in response.json()["content"]
