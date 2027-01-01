import { Component, ElementRef, inject, signal, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Api, Source } from './api';

interface Exchange {
  id: number;
  question: string;
  answer: string;
  sources: Source[];
  state: 'running' | 'done' | 'error';
}

@Component({
  selector: 'app-ask',
  imports: [FormsModule],
  templateUrl: './ask.html',
  styleUrl: './ask.css',
})
export class Ask {
  private readonly api = inject(Api);
  private readonly end = viewChild<ElementRef<HTMLElement>>('end');
  private abort?: AbortController;
  protected readonly examples = [
    "What's new in AI agents this week?",
    'Which course should a Java developer start with?',
    'Which certification is best for building agents on Azure?',
    'Quelles sont les dernières actualités sur la sécurité de l’IA ?',
  ];
  protected readonly kinds = { NEWS: 'News', COURSE: 'Course', CERTIFICATION: 'Certification' };
  protected readonly exchanges = signal<Exchange[]>([]);
  protected readonly running = signal(false);
  protected input = '';

  protected async send(question = this.input): Promise<void> {
    question = question.trim();
    if (!question || this.running()) return;

    const id = this.exchanges().length;
    this.input = '';
    this.running.set(true);
    this.exchanges.update((list) => [...list, { id, question, answer: '', sources: [], state: 'running' }]);
    this.abort = new AbortController();
    setTimeout(() => this.end()?.nativeElement.scrollIntoView?.({ behavior: 'smooth', block: 'end' }));

    try {
      for await (const event of this.api.stream('/api/ask', { text: question }, this.abort.signal)) {
        if (event.type === 'sources') this.change(id, () => ({ sources: event.data }));
        else if (event.type === 'text') this.change(id, (e) => ({ answer: e.answer + event.data.text }));
        else if (event.type === 'error') this.change(id, () => ({ answer: event.data.text, state: 'error' }));
        else if (event.type === 'end') this.change(id, () => ({ state: 'done' }));
      }
      // The stream closed without an "end" event: the answer is incomplete.
      if (this.exchanges()[id].state === 'running') throw new Error('Stream interrupted');
    } catch {
      const stopped = this.abort.signal.aborted;
      this.change(id, (e) => ({
        state: stopped ? 'done' : 'error',
        answer: stopped ? `${e.answer}\n\n[Stopped]`.trim() : 'The server is not answering. Check that the backend is running, then try again.',
      }));
    } finally {
      this.running.set(false);
    }
  }

  protected stop(): void {
    this.abort?.abort();
  }

  /** Splits "text [1]" so that [1] becomes a link to its source. Unknown numbers stay as text. */
  protected pieces(exchange: Exchange): { text: string; source?: Source }[] {
    return exchange.answer
      .split(/(\[\d+\])/)
      .filter(Boolean)
      .map((text) => ({ text, source: exchange.sources.find((s) => `[${s.number}]` === text) }));
  }

  private change(id: number, update: (e: Exchange) => Partial<Exchange>): void {
    this.exchanges.update((list) => list.map((e) => (e.id === id ? { ...e, ...update(e) } : e)));
  }
}
