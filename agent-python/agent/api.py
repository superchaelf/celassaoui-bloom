"""HTTP API of the agent. Same event format (SSE) as the Java backend."""

import json
import logging
from collections.abc import AsyncIterator
from typing import Annotated, Literal

from fastapi import FastAPI
from fastapi.responses import StreamingResponse
from pydantic import BaseModel, StringConstraints, conint

from agent import tools
from agent.coach import build_path
from agent.model import choose_model

log = logging.getLogger("uvicorn.error")

app = FastAPI(title="CElassaoui Bloom learning coach")


class PathRequest(BaseModel):
    goal: Annotated[str, StringConstraints(strip_whitespace=True, min_length=3, max_length=500)]
    level: Literal["Beginner", "Intermediate", "Advanced"]
    hours: conint(ge=1, le=40)


@app.post("/agent/path")
async def start(request: PathRequest) -> StreamingResponse:
    return StreamingResponse(_events(request), media_type="text/event-stream")


async def _events(request: PathRequest) -> AsyncIterator[str]:
    try:
        available = await tools.mcp_tools()
        async for type_, text in build_path(choose_model(), available, request.goal, request.level, request.hours):
            yield _sse(type_, text)
        yield _sse("end", "")
    except Exception:  # the detail goes to the log, never into the response
        log.exception("Learning path failed")
        yield _sse("error", "The coach could not finish. Check that the backend is running, then try again.")


def _sse(type_: str, text: str) -> str:
    return f"event:{type_}\ndata:{json.dumps({'text': text}, ensure_ascii=False)}\n\n"
