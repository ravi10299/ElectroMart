import { computed, signal } from '@angular/core';
import { Observable, Subscription } from 'rxjs';
import { CatalogProblem } from './catalog-api.service';
import { CatalogPage, CatalogQuery } from './catalog.models';

export class CatalogList<T> {
  readonly items = signal<readonly T[]>([]);
  readonly page = signal(0);
  readonly size = 20;
  readonly total = signal(0);
  readonly loading = signal(false);
  readonly error = signal('');
  readonly hasNext = computed(() => this.page() < 10_000 && (this.page() + 1) * this.size < this.total());
  readonly first = computed(() => this.items().length ? this.page() * this.size + 1 : 0);
  readonly last = computed(() => this.items().length ? this.page() * this.size + this.items().length : 0);
  private request: Subscription | undefined;
  private generation = 0;

  constructor(private readonly loader: (query: CatalogQuery) => Observable<CatalogPage<T>>) {}

  load(query: CatalogQuery): void {
    this.request?.unsubscribe();
    const generation = ++this.generation;
    this.loading.set(true);
    this.error.set('');
    this.items.set([]);
    this.page.set(query.page ?? 0);
    this.request = this.loader({ ...query, size: this.size }).subscribe({
      next: result => {
        if (generation !== this.generation) return;
        this.items.set(result.items);
        this.total.set(result.totalElements);
        this.page.set(result.page);
        this.loading.set(false);
      },
      error: (error: unknown) => {
        if (generation !== this.generation) return;
        this.loading.set(false);
        this.error.set(error instanceof CatalogProblem ? error.message : 'The catalogue could not be loaded. Try again.');
      },
    });
  }

  destroy(): void { this.generation += 1; this.request?.unsubscribe(); }
}
