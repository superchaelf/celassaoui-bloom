import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { CatalogItem, PlanItem, StreamEvent, readEvents } from './api';
import { App } from './app';

const COURSE = {
  id: 'c1', kind: 'COURSE', title: 'Agents Course', provider: 'HF', url: 'https://x.test', level: 'Beginner',
  skills: ['Agents'], cost: 'Free', duration: '3 h', validity: null, pick: null, why: 'Good', note: null, checkedOn: '2027-01-01',
} as CatalogItem;
const NEWS = {
  articles: [
    { id: 'a', title: 'New agent SDK', url: 'https://x.test/a', source: 'S', language: 'en', summary: '', topic: 'AGENTS', publishedAt: '2026-12-31T10:00:00Z' },
    { id: 'b', title: 'A funding round', url: 'https://x.test/b', source: 'S', language: 'en', summary: '', topic: 'INDUSTRY', publishedAt: '2026-12-30T10:00:00Z' },
  ],
  sources: [{ name: 'S', available: true }, { name: 'Broken', available: false }],
  refreshedAt: '2027-01-01T08:00:00Z',
};
let plan: PlanItem[];
let posts: string[];

function sse(events: StreamEvent[]): Response {
  return new Response(events.map((e) => `event:${e.type}\ndata:${JSON.stringify(e.data)}\n\n`).join(''));
}

async function show(hash: string) {
  location.hash = hash;
  const fixture = TestBed.createComponent(App);
  const settle = async () => {
    for (let i = 0; i < 5; i++) {
      await new Promise((r) => setTimeout(r));
      await fixture.whenStable();
    }
  };
  await settle();
  return { page: fixture.nativeElement as HTMLElement, settle };
}

const button = (root: Element, text: string) =>
  [...root.querySelectorAll('button')].find((b) => b.textContent!.trim() === text)!;

beforeEach(() => {
  plan = [];
  posts = [];
  vi.stubGlobal('fetch', async (path: string, init?: RequestInit) => {
    if (init?.method === 'POST') posts.push(path);
    if (path === '/api/news') return Response.json(NEWS);
    if (path === '/api/catalog') return Response.json([COURSE]);
    if (path === '/api/ask')
      return sse([
        { type: 'sources', data: [{ number: 1, kind: 'COURSE', title: 'Agents Course', publisher: 'HF', url: 'https://x.test', excerpt: '' }] },
        { type: 'text', data: { text: 'Start here [1], not [7]' } },
        { type: 'end', data: { text: '' } },
      ]);
    if (path.endsWith('/accept')) plan = [{ ...plan[0], status: 'ACTIVE' }];
    return Response.json(plan);
  });
});

afterEach(() => vi.unstubAllGlobals());

describe('App', () => {
  it('shows AI in IT first, and everything on demand', async () => {
    const { page, settle } = await show('news');
    const news = page.querySelector('app-news')!;
    expect(news.textContent).toContain('New agent SDK');
    expect(news.textContent).not.toContain('A funding round');
    expect(news.textContent).toContain('Not reachable right now: Broken');
    button(news, 'Everything').click();
    await settle();
    expect(news.textContent).toContain('A funding round');
  });

  it('turns [1] into a link and leaves unknown numbers as text', async () => {
    const { page, settle } = await show('ask');
    page.querySelector<HTMLButtonElement>('.examples button')!.click();
    await settle();
    expect(page.querySelectorAll('.cite').length).toBe(1);
    expect(page.querySelector('.answer')!.textContent).toContain('not [7]');
  });

  it('moves a suggestion into the plan only after "Accept"', async () => {
    plan = [{ id: 'p1', catalogId: 'c1', dueDate: '2099-01-01', reason: 'Fits you', status: 'SUGGESTED' }];
    const { page, settle } = await show('plan');
    expect(posts).toEqual([]);
    button(page.querySelector('app-plan')!, 'Accept').click();
    await settle();
    expect(posts).toEqual(['/api/plan/p1/accept']);
    expect(page.querySelector('.suggested')).toBeNull();
    expect(button(page.querySelector('app-plan')!, 'Mark as done')).toBeTruthy();
  });
});

describe('readEvents', () => {
  it('rebuilds an event cut in the middle of an accent', async () => {
    const bytes = new TextEncoder().encode('event:text\ndata:{"text":"été"}\n\n');
    const cut = bytes.indexOf(0xc3) + 1;
    const stream = new ReadableStream<Uint8Array>({
      start(c) {
        c.enqueue(bytes.slice(0, cut));
        c.enqueue(bytes.slice(cut));
        c.close();
      },
    });
    const received: StreamEvent[] = [];
    for await (const e of readEvents(stream)) received.push(e);
    expect(received).toEqual([{ type: 'text', data: { text: 'été' } }]);
  });
});
