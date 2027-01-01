import { Injectable, computed, signal } from '@angular/core';

export type Topic = 'SECURITY' | 'AGENTS' | 'DEV_TOOLS' | 'CLOUD' | 'MODELS' | 'INDUSTRY';

export interface Article {
  id: string;
  title: string;
  url: string;
  source: string;
  language: string;
  summary: string;
  topic: Topic;
  publishedAt: string;
}

export interface News {
  articles: Article[];
  sources: { name: string; available: boolean; checkedAt: string | null }[];
  refreshedAt: string | null;
}

export type Level = 'Beginner' | 'Intermediate' | 'Advanced';

export interface CatalogItem {
  id: string;
  kind: 'COURSE' | 'CERTIFICATION';
  title: string;
  provider: string;
  url: string;
  level: Level;
  skills: string[];
  cost: string;
  duration: string;
  validity: string | null;
  pick: string | null;
  why: string;
  note: string | null;
  checkedOn: string;
}

export interface PlanItem {
  id: string;
  catalogId: string;
  dueDate: string;
  reason: string;
  status: 'SUGGESTED' | 'ACTIVE' | 'DONE';
}

export interface Source {
  number: number;
  kind: 'NEWS' | 'COURSE' | 'CERTIFICATION';
  title: string;
  publisher: string;
  url: string;
  excerpt: string;
}

export type StreamEvent =
  | { type: 'sources'; data: Source[] }
  | { type: 'step' | 'text' | 'end' | 'error'; data: { text: string } };

/** Reads an SSE stream. An event can arrive cut in two, so the rest is kept for the next read. */
export async function* readEvents(stream: ReadableStream<Uint8Array>): AsyncGenerator<StreamEvent> {
  const reader = stream.getReader();
  const decoder = new TextDecoder();
  let buffer = '';
  try {
    while (true) {
      const { done, value } = await reader.read();
      if (done) return;
      buffer += decoder.decode(value, { stream: true });
      const blocks = buffer.split('\n\n');
      buffer = blocks.pop()!;
      for (const block of blocks) {
        const lines = block.split('\n');
        const type = lines.find((l) => l.startsWith('event:'))?.slice(6).trim();
        const data = lines.find((l) => l.startsWith('data:'))?.slice(5);
        if (type && data) yield { type, data: JSON.parse(data) } as StreamEvent;
      }
    }
  } finally {
    await reader.cancel();
  }
}

/** A date as YYYY-MM-DD in local time (toISOString would shift it to UTC). */
export function isoDate(daysFromNow: number): string {
  const d = new Date();
  d.setDate(d.getDate() + daysFromNow);
  return [d.getFullYear(), d.getMonth() + 1, d.getDate()].map((n) => String(n).padStart(2, '0')).join('-');
}

@Injectable({ providedIn: 'root' })
export class Api {
  readonly catalog = signal<CatalogItem[]>([]);
  readonly plan = signal<PlanItem[]>([]);
  /** Ids already suggested or planned: their button changes in the lists. */
  readonly planned = computed(
    () => new Set(this.plan().filter((p) => p.status === 'ACTIVE').map((p) => p.catalogId)),
  );

  async loadCatalog(): Promise<void> {
    this.catalog.set(await this.json<CatalogItem[]>('/api/catalog'));
  }

  async loadPlan(): Promise<void> {
    this.plan.set(await this.json<PlanItem[]>('/api/plan'));
  }

  news(refresh = false): Promise<News> {
    return refresh ? this.json('/api/news/refresh', {}) : this.json('/api/news');
  }

  async addToPlan(item: CatalogItem): Promise<void> {
    const dueDate = isoDate(item.kind === 'COURSE' ? 28 : 70);
    await this.json('/api/plan', { catalogId: item.id, dueDate });
    await this.loadPlan();
  }

  async changePlan(id: string, action: 'accept' | 'complete' | 'remove' | 'due-date', body: object = {}): Promise<void> {
    try {
      await this.json(`/api/plan/${id}/${action}`, body);
    } finally {
      await this.loadPlan(); // even after an error, show what the server really holds
    }
  }

  // fetch rather than EventSource, which cannot send a POST request.
  async *stream(path: '/api/ask' | '/agent/path', body: object, signal: AbortSignal): AsyncGenerator<StreamEvent> {
    const response = await fetch(path, { ...this.post(body), signal });
    if (!response.ok || !response.body) throw new Error(`HTTP ${response.status}`);
    yield* readEvents(response.body);
  }

  private async json<T>(path: string, body?: object): Promise<T> {
    const response = await fetch(path, body && this.post(body));
    if (!response.ok) {
      const problem = await response.json().catch(() => null);
      throw new Error(problem?.detail ?? 'The server is not answering. Check that the backend is running.');
    }
    return response.json();
  }

  private post(body: object): RequestInit {
    return { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) };
  }
}
