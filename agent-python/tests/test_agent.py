import asyncio
import json
from types import SimpleNamespace

import pytest
from fastapi.testclient import TestClient
from langchain.agents.middleware.model_call_limit import ModelCallLimitExceededError
from langchain_core.messages import AIMessage
from langchain_core.tools import tool

from agent import api, tools
from agent.coach import MAX_MODEL_CALLS, build_path
from agent.model import DemoModel


def entry(id_, level):
    return {"id": id_, "title": id_, "provider": "P", "level": level, "cost": "Free", "why": "Good fit", "note": None}


class FakeBackend:
    def __init__(self, courses=(), certifications=()):
        self.suggested = []

        @tool
        def search_courses(query: str) -> str:
            """Courses."""
            return json.dumps(list(courses))

        @tool
        def search_certifications(query: str) -> str:
            """Certifications."""
            return json.dumps(list(certifications))

        @tool
        def suggest_plan_item(catalogId: str, dueDate: str, reason: str) -> str:
            """Suggest."""
            self.suggested.append((catalogId, dueDate))
            return "Suggestion saved."

        self.tools = [search_courses, search_certifications, suggest_plan_item]


def run(model, available, goal="Build agents"):
    async def read():
        return [e async for e in build_path(model, available, goal, "Beginner", 5)]

    return asyncio.run(read())


def test_searches_suggests_in_order_then_writes():
    backend = FakeBackend([entry("hard", "Advanced"), entry("easy", "Beginner")], [entry("exam", "Advanced")])
    events = run(DemoModel(), backend.tools)

    assert [type_ for type_, _ in events] == ["step"] * 4 + ["text"]
    assert [id_ for id_, _ in backend.suggested] == ["easy", "exam"]  # right level first, else the closest
    assert backend.suggested[0][1] < backend.suggested[1][1]


def test_says_so_when_nothing_matches():
    backend = FakeBackend()
    assert "Nothing in the catalog" in run(DemoModel(), backend.tools)[-1][1]
    assert backend.suggested == []


def test_stops_an_agent_going_in_circles():
    class Loop(DemoModel):
        calls: list = []

        def _answer(self, messages):
            self.calls.append(1)
            return AIMessage("", tool_calls=[{"name": "search_courses", "args": {"query": "x"}, "id": str(len(self.calls))}])

    model = Loop()
    with pytest.raises(ModelCallLimitExceededError):
        run(model, FakeBackend().tools)
    assert len(model.calls) == MAX_MODEL_CALLS


def test_ignores_mcp_tools_outside_the_allow_list(monkeypatch):
    class Client:
        def __init__(self, _):
            pass

        async def get_tools(self):
            return [SimpleNamespace(name="search_news"), SimpleNamespace(name="accept_plan_item")]

    monkeypatch.setattr(tools, "MultiServerMCPClient", Client)
    assert [t.name for t in asyncio.run(tools.mcp_tools())] == ["search_news"]


def test_hides_error_details(monkeypatch):
    async def broken():
        raise RuntimeError("secret detail")

    monkeypatch.setattr(tools, "mcp_tools", broken)
    body = {"goal": "Build agents", "level": "Beginner", "hours": 5}
    answer = TestClient(api.app).post("/agent/path", json=body).text
    assert "event:error" in answer and "secret detail" not in answer


def test_refuses_an_empty_goal():
    assert TestClient(api.app).post("/agent/path", json={"goal": "  ", "level": "Beginner", "hours": 5}).status_code == 422
