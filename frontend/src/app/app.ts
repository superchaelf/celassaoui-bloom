import { Component, computed, inject, signal } from '@angular/core';
import { Api } from './api';
import { Ask } from './ask';
import { Catalog } from './catalog';
import { NewsPage } from './news';
import { Plan } from './plan';

const VIEWS = ['news', 'courses', 'certifications', 'ask', 'plan'] as const;
type View = (typeof VIEWS)[number];

@Component({
  selector: 'app-root',
  imports: [Ask, Catalog, NewsPage, Plan],
  templateUrl: './app.html',
  styleUrl: './app.css',
  host: { '(window:hashchange)': 'view.set(fromAddress())' },
})
export class App {
  private readonly api = inject(Api);
  // The view is in the address (#courses), so reload, bookmarks and the back button work.
  protected readonly view = signal<View>(this.fromAddress());
  protected readonly loadError = signal('');
  protected readonly tabs: { view: View; label: string }[] = [
    { view: 'news', label: 'News' },
    { view: 'courses', label: 'Courses' },
    { view: 'certifications', label: 'Certifications' },
    { view: 'ask', label: 'Ask' },
    { view: 'plan', label: 'My plan' },
  ];
  protected readonly suggestions = computed(
    () => this.api.plan().filter((p) => p.status === 'SUGGESTED').length,
  );

  constructor() {
    this.load();
  }

  protected async load(): Promise<void> {
    this.loadError.set('');
    try {
      await Promise.all([this.api.loadCatalog(), this.api.loadPlan()]);
    } catch {
      this.loadError.set('Courses, certifications and your plan could not be loaded. Check that the backend is running.');
    }
  }

  protected fromAddress(): View {
    const name = location.hash.slice(1) as View;
    return VIEWS.includes(name) ? name : 'news';
  }
}
