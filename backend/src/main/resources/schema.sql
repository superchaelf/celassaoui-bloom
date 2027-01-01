CREATE EXTENSION IF NOT EXISTS vector;

-- No vector index on purpose. With a few hundred rows an exact scan is instant, whereas an HNSW index
-- applies the "kind" filter after its search and could miss the few certifications among the news.
CREATE TABLE IF NOT EXISTS vector_store (
    id        uuid PRIMARY KEY,
    content   text NOT NULL,
    metadata  jsonb NOT NULL,
    embedding vector(384) NOT NULL
);

CREATE TABLE IF NOT EXISTS article (
    id            uuid PRIMARY KEY,
    title         text NOT NULL,
    url           text NOT NULL,
    source        varchar(80) NOT NULL,
    language      varchar(5) NOT NULL,
    summary       text NOT NULL,
    topic         varchar(20) NOT NULL,
    published_at  timestamptz NOT NULL,
    indexed       boolean NOT NULL DEFAULT false
);
CREATE INDEX IF NOT EXISTS article_published_idx ON article (published_at DESC);

CREATE TABLE IF NOT EXISTS plan_item (
    id          uuid PRIMARY KEY,
    catalog_id  varchar(80) NOT NULL,
    due_date    date NOT NULL,
    reason      varchar(500) NOT NULL,
    status      varchar(20) NOT NULL CHECK (status IN ('SUGGESTED', 'ACTIVE', 'DONE', 'REMOVED')),
    created_at  timestamptz NOT NULL DEFAULT now()
);
-- The same course cannot be suggested or planned twice at the same time.
CREATE UNIQUE INDEX IF NOT EXISTS plan_item_open_idx ON plan_item (catalog_id) WHERE status IN ('SUGGESTED', 'ACTIVE');
