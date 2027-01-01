"""The tools given to the agent, discovered over MCP from the Java backend."""

import os

from langchain_core.tools import BaseTool
from langchain_mcp_adapters.client import MultiServerMCPClient

MCP_URL = os.getenv("MCP_URL", "http://127.0.0.1:8180/mcp")

# Allow list: a tool added to the server later is not handed to the agent by accident.
ALLOWED = {"search_courses", "search_certifications", "search_news", "suggest_plan_item"}


async def mcp_tools() -> list[BaseTool]:
    client = MultiServerMCPClient({"bloom": {"transport": "streamable_http", "url": MCP_URL}})
    return [tool for tool in await client.get_tools() if tool.name in ALLOWED]
