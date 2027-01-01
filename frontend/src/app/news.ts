import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { Api, News, Topic } from './api';

type Filter = 'IT' | 'ALL' | Topic;

@Component({
  selector: 'app-news',
  imports: [DatePipe],
  templateUrl: './news.html',
  styleUrl: './news.css',
})
export class NewsPage {
  private readonly api = inject(Api);
  private retries = 0;
  protected readonly labels: Record<Topic, string> = {
    AGENTS: 'Agents',
    DEV_TOOLS: 'Developer tools',
    CLOUD: 'Cloud and hardware',
    MODELS: 'Models',
    SECURITY: 'Security',
    INDUSTRY: 'Industry',
  };
  protected readonly filters: { value: Filter; label: string }[] = [
    { value: 'IT', label: 'AI in IT' },
    ...(Object.keys(this.labels) as Topic[]).map((value) => ({ value, label: this.labels[value] })),
    { value: 'ALL', label: 'Everything' },
  ];
  protected readonly news = signal<News | null>(null);
  protected readonly filter = signal<Filter>('IT');
  protected readonly words = signal('');
  protected readonly shown = signal(20);
  protected readonly loading = signal(false);
  protected readonly error = signal('');

  protected readonly articles = computed(() => {
    const filter = this.filter();
    const words = this.words().toLowerCase().split(/\s+/).filter(Boolean);
    return (this.news()?.articles ?? []).filter((a) => {
      const text = `${a.title} ${a.summary} ${a.source}`.toLowerCase();
      const topic = filter === 'ALL' || (filter === 'IT' ? a.topic !== 'INDUSTRY' : a.topic === filter);
      return topic && words.every((word) => text.includes(word));
    });
  });
  protected readonly unavailable = computed(() =>
    (this.news()?.sources ?? []).filter((s) => !s.available).map((s) => s.name).join(', '),
  );

  constructor() {
    this.load();
  }

  protected async load(refresh = false): Promise<void> {
    this.loading.set(true);
    this.error.set('');
    try {
      this.news.set(await this.api.news(refresh));
      // Very first start: the backend is still downloading the feeds.
      if (!this.news()!.articles.length && this.retries++ < 20) setTimeout(() => this.load(), 3000);
    } catch (e) {
      this.error.set((e as Error).message);
    } finally {
      this.loading.set(false);
    }
  }

  protected choose(filter: Filter): void {
    this.filter.set(filter);
    this.shown.set(20);
  }

  protected search(words: string): void {
    this.words.set(words);
    this.shown.set(20);
  }
}
