"""Amazon Bedrock의 예전 방식(bedrock-runtime, InvokeModel)으로 Claude를 부른다.

새 방식(bedrock-mantle)에 없는 모델(Claude Opus 4.6·Sonnet 4.6 등)이나, 계정에 새 방식 접근이
아직 열리지 않았을 때 쓴다 (2026-11 확인: 새 AWS 계정은 mantle에서 모든 모델이 막혀 있고,
runtime의 4.6 세대만 호출된다).

SDK의 AnthropicBedrock 대신 직접 HTTPS로 부르는 이유: 최신 SDK는 Bedrock에도 API 버전
2026-10-21을 보내는데, 4.6 이하 모델은 Bedrock에서 그 버전을 받지 못해 400이 날 수 있다.
여기서는 요청 본문의 anthropic_version을 직접 정한다.

ClaudeJson이 쓰는 부분만 SDK 클라이언트처럼 흉내 낸다: client.messages.create(...)가
stop_reason·content·usage를 가진 응답을 돌려주고, 실패하면 anthropic의 예외를 던진다.
인증은 Bedrock API 키(환경변수 AWS_BEARER_TOKEN_BEDROCK)만 지원한다. 키는 로그에 남기지 않는다.
"""
from __future__ import annotations

import json
import time
from types import SimpleNamespace
from urllib.parse import quote

ANTHROPIC_VERSION = "bedrock-2023-05-31"
RETRY_STATUS = {408, 409, 429}
MAX_RETRIES = 2


def _namespace(value):
    """dict를 점(.)으로 읽는 객체로 바꾼다 (message.usage.input_tokens처럼)."""
    return json.loads(json.dumps(value), object_hook=lambda d: SimpleNamespace(**d))


class _Messages:
    def __init__(self, http, region: str):
        self._http = http
        self._region = region

    def create(self, *, model: str, max_tokens: int, messages: list, system: str | None = None,
               output_config: dict | None = None):
        import anthropic
        import httpx

        # InvokeModel은 모델을 주소에 넣고, 본문에는 model 대신 anthropic_version을 넣는다
        body = {"anthropic_version": ANTHROPIC_VERSION, "max_tokens": max_tokens, "messages": messages}
        if system:
            body["system"] = system
        if output_config:
            body["output_config"] = output_config
        url = f"https://bedrock-runtime.{self._region}.amazonaws.com/model/{quote(model, safe='')}/invoke"

        for attempt in range(MAX_RETRIES + 1):
            try:
                response = self._http.post(url, json=body)
            except httpx.HTTPError as e:
                if attempt < MAX_RETRIES:
                    time.sleep(1.5 * (attempt + 1))
                    continue
                raise anthropic.APIConnectionError(request=getattr(e, "request", None)
                                                   or httpx.Request("POST", url)) from e
            status = response.status_code
            if status == 200:
                message = _namespace(response.json())
                # 필드가 빠진 응답이어도 ClaudeJson이 읽는 속성은 항상 있게 한다
                for name, default in (("stop_reason", None), ("stop_details", None), ("content", [])):
                    if not hasattr(message, name):
                        setattr(message, name, default)
                if not hasattr(message, "usage"):
                    message.usage = SimpleNamespace(input_tokens=0, output_tokens=0)
                return message
            if (status in RETRY_STATUS or status >= 500) and attempt < MAX_RETRIES:
                # 분당 호출 한도(Opus 4.6은 5회)에 걸리면 잠깐 쉬었다가 다시 보낸다
                time.sleep(2.0 * (attempt + 1))
                continue
            raise _status_error(response)
        raise AssertionError("unreachable")


def _status_error(response):
    """HTTP 오류를 SDK와 같은 예외로 바꾼다 (ClaudeJson이 종류별로 처리한다)."""
    import anthropic

    try:
        body = response.json()
        text = body.get("message") or body.get("Message") or json.dumps(body, ensure_ascii=False)
    except ValueError:
        body, text = None, response.text[:300]
    kinds = {400: anthropic.BadRequestError, 401: anthropic.AuthenticationError,
             403: anthropic.PermissionDeniedError, 404: anthropic.NotFoundError,
             429: anthropic.RateLimitError}
    cls = kinds.get(response.status_code)
    if cls is None:
        cls = anthropic.InternalServerError if response.status_code >= 500 else anthropic.APIStatusError
    return cls(str(text), response=response, body=body)


class BedrockRuntimeClient:
    """`client.messages.create(...)`만 있는 최소 클라이언트."""

    def __init__(self, region: str, bearer_token: str, timeout: float = 40.0, transport=None):
        import httpx

        if not region:
            raise ValueError("AWS_REGION이 필요합니다 (예: ap-northeast-2).")
        if not bearer_token:
            raise ValueError("AWS_BEARER_TOKEN_BEDROCK(Bedrock API 키)이 필요합니다.")
        self._http = httpx.Client(timeout=timeout, transport=transport,
                                  headers={"Authorization": f"Bearer {bearer_token.strip()}",
                                           "content-type": "application/json"})
        self.messages = _Messages(self._http, region.strip())
