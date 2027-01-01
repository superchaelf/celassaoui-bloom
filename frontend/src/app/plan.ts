import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Api, CatalogItem, Level, PlanItem, isoDate } from './api';

type Entry = PlanItem & { item: CatalogItem };

@Component({
  selector: 'app-plan',
  imports: [DatePipe, FormsModule],
  templateUrl: './plan.html',
  styleUrl: './plan.css',
})
export class Plan {
  private readonly api = inject(Api);
  protected readonly levels: Level[] = ['Beginner', 'Intermediate', 'Advanced'];
  protected readonly today = isoDate(0);
  protected goal = '';
  protected level: Level = 'Intermediate';
  protected hours = 5;

  protected readonly running = signal(false);
  protected readonly steps = signal<string[]>([]);
  protected readonly advice = signal('');
  protected readonly coachError = signal('');
  protected readonly planError = signal('');

  private readonly entries = computed<Entry[]>(() =>
    this.api.plan().flatMap((p) => {
      const item = this.api.catalog().find((c) => c.id === p.catalogId);
      return item ? [{ ...p, item }] : [];
    }),
  );
  protected readonly suggested = computed(() => this.entries().filter((e) => e.status === 'SUGGESTED'));
  protected readonly active = computed(() => this.entries().filter((e) => e.status === 'ACTIVE'));
  protected readonly done = computed(() => this.entries().filter((e) => e.status === 'DONE'));

  protected async askCoach(): Promise<void> {
    const goal = this.goal.trim();
    if (goal.length < 3 || this.running()) return;
    this.running.set(true);
    this.steps.set([]);
    this.advice.set('');
    this.coachError.set('');
    try {
      let ended = false;
      const body = { goal, level: this.level, hours: this.hours };
      for await (const event of this.api.stream('/agent/path', body, AbortSignal.timeout(180_000))) {
        if (event.type === 'step') this.steps.update((s) => [...s, event.data.text]);
        else if (event.type === 'text') this.advice.set(event.data.text);
        else if (event.type === 'error') throw new Error(event.data.text);
        else if (event.type === 'end') ended = true;
      }
      if (!ended) throw new Error('The coach stopped before the end. Please try again.');
    } catch (e) {
      const message = (e as Error).message;
      this.coachError.set(
        message.startsWith('The coach') ? message : 'The coach is not answering. Check that the Python agent is running.',
      );
    } finally {
      this.running.set(false);
      this.api.loadPlan().catch(() => undefined);
    }
  }

  protected async change(id: string, action: 'accept' | 'complete' | 'remove'): Promise<void> {
    await this.run(() => this.api.changePlan(id, action));
  }

  protected async reschedule(entry: Entry, dueDate: string): Promise<void> {
    if (dueDate && dueDate !== entry.dueDate) await this.run(() => this.api.changePlan(entry.id, 'due-date', { dueDate }));
  }

  private async run(action: () => Promise<void>): Promise<void> {
    this.planError.set('');
    try {
      await action();
    } catch (e) {
      this.planError.set((e as Error).message);
    }
  }
}
