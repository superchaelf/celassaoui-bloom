import { DatePipe } from '@angular/common';
import { Component, computed, inject, input, signal } from '@angular/core';
import { Api, CatalogItem, Level } from './api';

@Component({
  selector: 'app-catalog',
  imports: [DatePipe],
  templateUrl: './catalog.html',
  styleUrl: './catalog.css',
})
export class Catalog {
  readonly kind = input.required<CatalogItem['kind']>();
  protected readonly api = inject(Api);
  protected readonly levels: (Level | 'All levels')[] = ['All levels', 'Beginner', 'Intermediate', 'Advanced'];
  protected readonly level = signal<Level | 'All levels'>('All levels');
  protected readonly adding = signal('');
  protected readonly error = signal<{ id: string; text: string } | null>(null);

  private readonly all = computed(() => this.api.catalog().filter((i) => i.kind === this.kind()));
  protected readonly available = computed(() =>
    this.levels.filter((l) => l === 'All levels' || this.all().some((i) => i.level === l)),
  );
  /** Recommended ones first; otherwise the order of the list. */
  protected readonly items = computed(() =>
    this.all()
      .filter((i) => this.level() === 'All levels' || i.level === this.level())
      .sort((a, b) => Number(!!b.pick) - Number(!!a.pick)),
  );

  protected async add(item: CatalogItem): Promise<void> {
    this.adding.set(item.id);
    this.error.set(null);
    try {
      await this.api.addToPlan(item);
    } catch (e) {
      this.error.set({ id: item.id, text: (e as Error).message });
    } finally {
      this.adding.set('');
    }
  }
}
