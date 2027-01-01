![CElassaoui Bloom](frontend/public/logo.svg)

# CElassaoui Bloom

The latest AI news for IT people, the courses worth following and the certifications that count, with an AI coach that builds a learning plan **and lets you decide**.

**Stack:** Java 17, Spring Boot 4.2, Spring AI 2.1, MCP, Python, LangChain, PostgreSQL + pgvector, Angular 21, Claude

## How it works

```mermaid
flowchart LR
  F[RSS feeds] -- every hour --> B[Spring Boot]
  B -- local E5 vectors --> D[(PostgreSQL + pgvector)]
  A[Angular] -- question --> B
  B -- question + sources --> C[Claude]
  A -- goal --> P[LangChain coach]
  P <-- reasoning --> C
  P -- MCP tools --> B
  B -- suggestions to accept --> A
```

- **News:** nine feeds, sorted by topic. "AI in IT" hides general industry news. One broken source never blocks the others, and it is tried again every five minutes.
- **Courses and certifications:** a hand-picked list in `backend/src/main/resources/catalog.json`. Each entry has the date it was checked. It does not update itself.
- **Ask:** RAG over the three, in English or French, with clickable citations.
- **Search:** by meaning (E5 vectors) and by words (PostgreSQL full text), merged by rank. A small local model then rereads the 12 best candidates and rejects the ones that do not answer. Price and level are real fields, so "the cheapest AWS exam" or "under $150" is a filter, not a guess.
- **My plan:** the coach chooses its own tools, then suggests steps.

## The agent cannot act alone

| MCP tool | Effect |
|---|---|
| `search_courses`, `search_certifications`, `search_news` | Read |
| `suggest_plan_item` | Saves a suggestion, never a plan step |

No tool can accept a suggestion: only the web page does. The agent stops after 10 model calls.

## Run it

Requires Java 17+, Node 22.12+ and Python 3.11+. The first start downloads the embedding model and the reranker (about 270 MB in all).

```bash
./start.sh
```

Then open http://localhost:4300. Without an API key the app runs in demo mode: real news, search and tools, but no generative AI. For answers written by Claude, set `ANTHROPIC_API_KEY` before starting. `CLAUDE_MODEL` changes the model.

Any MCP client can also use the tools at `http://127.0.0.1:8180/mcp`.

## Test it

```bash
cd backend && ./mvnw test
```

```bash
cd agent-python && .venv/bin/pip install -r requirements-dev.txt && .venv/bin/python -m pytest
```

```bash
cd frontend && npx ng test --watch=false
```

`BloomIT` also checks search quality and the plan on a real database. It empties the plan and the articles, so give it a throwaway one:

```bash
cd db-local && DB_PORT=5435 DB_DIR=/tmp/bloom-test node server.mjs
```

```bash
cd backend && BLOOM_IT=true SPRING_PROFILES_ACTIVE=local SPRING_DATASOURCE_URL='jdbc:postgresql://localhost:5435/bloom?prepareThreshold=0' ./mvnw test -Dtest=BloomIT
```

## Limits

- No login: one plan, and the servers only listen on this machine.
- Topics come from keywords, so an article is sometimes filed in the wrong place.
- The reranker underrates news headlines. A general question about the news, without a name or "latest", can find nothing.
- The quality of the answers written by Claude is not measured yet.
