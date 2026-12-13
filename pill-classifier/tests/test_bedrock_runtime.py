"""예전 방식(bedrock-runtime InvokeModel) 클라이언트를 가짜 HTTP 응답으로 검증한다. 실제 호출은 하지 않는다."""
import json
import sys
from pathlib import Path

import anthropic
import httpx
import pytest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from pillid import bedrock_runtime  # noqa: E402
from pillid.bedrock_runtime import BedrockRuntimeClient  # noqa: E402
from pillid.vision import AiError, ClaudeJson, claude_from_env  # noqa: E402

OK = {"type": "message", "role": "assistant", "model": "claude-opus-4-6", "stop_reason": "end_turn",
      "content": [{"type": "text", "text": '{"ok": true}'}], "container": None,
      "usage": {"input_tokens": 12, "output_tokens": 7}}
MODEL = "global.anthropic.claude-opus-4-6-v1"


def client_with(handler):
    seen = []

    def wrapped(request):
        seen.append(request)
        return handler(request)

    return BedrockRuntimeClient("ap-northeast-2", "test-token", transport=httpx.MockTransport(wrapped)), seen


@pytest.fixture(autouse=True)
def no_sleep(monkeypatch):
    monkeypatch.setattr(bedrock_runtime.time, "sleep", lambda s: None)


def test_request_is_invoke_model_shape():
    client, seen = client_with(lambda r: httpx.Response(200, json=OK))
    message = client.messages.create(model=MODEL, max_tokens=100, system="sys",
                                     output_config={"effort": "low"},
                                     messages=[{"role": "user", "content": [{"type": "text", "text": "x"}]}])

    request = seen[0]
    # 모델은 주소에, 키는 Authorization에, 본문에는 model 대신 anthropic_version
    assert str(request.url) == f"https://bedrock-runtime.ap-northeast-2.amazonaws.com/model/{MODEL}/invoke"
    assert request.headers["authorization"] == "Bearer test-token"
    body = json.loads(request.content)
    assert "model" not in body
    assert body["anthropic_version"] == "bedrock-2023-05-31"
    assert body["max_tokens"] == 100 and body["system"] == "sys"
    assert body["output_config"] == {"effort": "low"}
    # ClaudeJson이 읽는 모양
    assert message.stop_reason == "end_turn"
    assert message.content[0].type == "text" and message.content[0].text == '{"ok": true}'
    assert message.usage.input_tokens == 12 and message.usage.output_tokens == 7
    assert message.stop_details is None


def test_model_id_with_colon_is_escaped_in_url():
    client, seen = client_with(lambda r: httpx.Response(200, json=OK))
    client.messages.create(model="global.anthropic.claude-haiku-4-5-20251001-v1:0", max_tokens=10, messages=[])
    assert "claude-haiku-4-5-20251001-v1%3A0/invoke" in str(seen[0].url)


def test_works_through_claude_json():
    client, _ = client_with(lambda r: httpx.Response(200, json=OK))
    result = ClaudeJson(client, MODEL).complete("pill-observe-v2", "system", [{"type": "text", "text": "x"}],
                                               {"type": "object"}, "low", 8000)
    assert result == {"ok": True}


def test_rate_limit_is_retried_then_succeeds():
    responses = [httpx.Response(429, json={"message": "Too many requests"}), httpx.Response(200, json=OK)]
    client, seen = client_with(lambda r: responses.pop(0))
    assert client.messages.create(model=MODEL, max_tokens=10, messages=[]).stop_reason == "end_turn"
    assert len(seen) == 2


def test_errors_become_sdk_exceptions_and_ai_errors():
    # 사용 목적 양식을 내지 않은 계정은 404로 답한다 → 설정 문제(BAD_REQUEST)로 알린다
    client, seen = client_with(lambda r: httpx.Response(404, json={"message": "Model use case details have not been submitted"}))
    with pytest.raises(anthropic.NotFoundError):
        client.messages.create(model=MODEL, max_tokens=10, messages=[])
    assert len(seen) == 1  # 404는 재시도하지 않는다
    with pytest.raises(AiError) as e:
        ClaudeJson(client, MODEL).complete("t", "s", [], {"type": "object"})
    assert e.value.kind == "BAD_REQUEST" and "use case" in str(e.value)

    client, _ = client_with(lambda r: httpx.Response(400, json={"message": "bad"}))
    with pytest.raises(anthropic.BadRequestError):
        client.messages.create(model=MODEL, max_tokens=10, messages=[])

    client, seen = client_with(lambda r: httpx.Response(503, text="oops"))
    with pytest.raises(AiError) as e:
        ClaudeJson(client, MODEL).complete("t", "s", [], {"type": "object"})
    assert e.value.kind == "UNAVAILABLE" and len(seen) == 3  # 5xx는 두 번 더 시도한다


def test_connection_failure_is_unavailable():
    def boom(request):
        raise httpx.ConnectError("no route", request=request)

    client, seen = client_with(boom)
    with pytest.raises(AiError) as e:
        ClaudeJson(client, MODEL).complete("t", "s", [], {"type": "object"})
    assert e.value.kind == "UNAVAILABLE" and len(seen) == 3


def test_provider_from_env(monkeypatch):
    monkeypatch.setenv("PILL_AI_PROVIDER", "bedrock-runtime")
    monkeypatch.setenv("AWS_REGION", "ap-northeast-2")
    monkeypatch.delenv("PILL_AI_MODEL", raising=False)
    monkeypatch.delenv("AWS_BEARER_TOKEN_BEDROCK", raising=False)
    with pytest.raises(ValueError):  # 키가 없으면 바로 알린다
        claude_from_env()
    monkeypatch.setenv("AWS_BEARER_TOKEN_BEDROCK", "test-token")
    claude = claude_from_env()
    assert isinstance(claude.client, BedrockRuntimeClient)
    assert claude.model == "global.anthropic.claude-opus-4-6-v1"
    monkeypatch.setenv("PILL_AI_MODEL", "global.anthropic.claude-sonnet-4-6")
    assert claude_from_env().model == "global.anthropic.claude-sonnet-4-6"
