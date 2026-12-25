import asyncio
import socket

import pytest
from fastapi import HTTPException

from app import main


def public_dns(host, port, family, socktype):
    return [(socket.AF_INET, socket.SOCK_STREAM, 6, "", ("93.184.216.34", port))]


def private_dns(host, port, family, socktype):
    return [(socket.AF_INET, socket.SOCK_STREAM, 6, "", ("127.0.0.1", port))]


def test_rejects_non_http_scheme():
    with pytest.raises(HTTPException):
        asyncio.run(main.normalize_public_url("file:///etc/passwd"))


def test_rejects_private_dns(monkeypatch):
    monkeypatch.setattr(main.socket, "getaddrinfo", private_dns)
    with pytest.raises(HTTPException):
        asyncio.run(main.normalize_public_url("http://example.test"))


def test_accepts_public_dns(monkeypatch):
    monkeypatch.setattr(main.socket, "getaddrinfo", public_dns)
    result = asyncio.run(main.normalize_public_url("https://example.com"))
    assert result == "https://example.com"


def test_add_target_awaits_validation(monkeypatch):
    monkeypatch.setattr(main.socket, "getaddrinfo", public_dns)
    main.opportunity_targets.clear()
    result = asyncio.run(main.add_target(main.TargetRequest(url="https://example.com")))
    assert result["added"] == "https://example.com"
    assert "https://example.com" in main.opportunity_targets
