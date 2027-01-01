"""The model: Claude when an API key is set, otherwise a free fixed scenario."""

import json
import os
import re
from datetime import date, timedelta
from typing import Any

from langchain_anthropic import ChatAnthropic
from langchain_core.language_models import BaseChatModel
from langchain_core.messages import AIMessage, BaseMessage, ToolMessage
from langchain_core.outputs import ChatGeneration, ChatResult


def choose_model() -> BaseChatModel:
    if os.getenv("ANTHROPIC_API_KEY"):
        return ChatAnthropic(model=os.getenv("CLAUDE_MODEL", "claude-opus-5-6"), max_tokens=16000)
    return DemoModel()


class DemoModel(BaseChatModel):
    """Plays the model's part without AI. The loop, the tools and the data stay real."""

    @property
    def _llm_type(self) -> str:
        return "demo"

    def bind_tools(self, tools: Any, **kwargs: Any) -> "DemoModel":
        return self

    def _generate(self, messages: list[BaseMessage], *args: Any, **kwargs: Any) -> ChatResult:
        return ChatResult(generations=[ChatGeneration(message=self._answer(messages))])

    def _answer(self, messages: list[BaseMessage]) -> AIMessage:
        request = next(m.text for m in messages if m.type == "human")
        goal = _between(request, "goal")
        level = _between(request, "level")
        results = [m for m in messages if isinstance(m, ToolMessage)]
        if not results:
            return _call("search_courses", {"query": f"{goal}. Level: {level}"})
        if len(results) == 1:
            return _call("search_certifications", {"query": f"{goal}. Level: {level}"})

        course = _best(results[0], level)
        certification = _best(results[1], level)
        choices = [(c, w) for c, w in ((course, 4), (certification, 10)) if c]
        if not choices:
            return AIMessage("Demo mode (no generative AI).\n\nNothing in the catalog matches this goal. Try other words.")
        if len(results) < 2 + len(choices):
            item, weeks = choices[len(results) - 2]
            return _call(
                "suggest_plan_item",
                {
                    "catalogId": item["id"],
                    "dueDate": (date.today() + timedelta(weeks=weeks)).isoformat(),
                    "reason": item["why"],
                },
            )
        steps = "\n".join(
            f"{n}. {item['title']} ({item['provider']}). {item['cost']}. {item.get('note') or ''}".strip()
            for n, (item, _) in enumerate(choices, 1)
        )
        return AIMessage(
            f"Demo mode (no generative AI): these are the closest matches to your goal.\n\n{steps}\n\n"
            "Accept or decline each suggestion below."
        )


def _between(text: str, tag: str) -> str:
    found = re.search(f"<{tag}>(.*?)</{tag}>", text, re.S)
    return found.group(1) if found else ""


def _best(result: ToolMessage, level: str) -> dict[str, Any] | None:
    """Results are sorted by relevance: take the first one at the right level, or simply the first."""
    if result.status == "error":
        return None
    items = json.loads(result.text or "[]")
    return next((i for i in items if i["level"] == level), items[0] if items else None)


def _call(tool: str, arguments: dict[str, Any]) -> AIMessage:
    name = arguments.get("catalogId", "search")
    return AIMessage("", tool_calls=[{"name": tool, "args": arguments, "id": f"call_{tool}_{name}"}])
