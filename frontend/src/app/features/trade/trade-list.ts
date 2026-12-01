import { computed, signal } from '@angular/core';
import { Observable, Subscription } from 'rxjs';
import { TradeProblem } from './trade-api.service';
import { TradePage } from './trade.models';

/** A cancelled or older request cannot replace a newer page. */
export class TradeList<T> {
  readonly items = signal<readonly T[]>([]);
  readonly page = signal(0);
  readonly size = 20;
  readonly total = signal(0);
  readonly version = signal<string | null>(null);
  readonly loading = signal(false);
  readonly loaded = signal(false);
  readonly error = signal('');
  readonly hasNext = computed(() => this.page() < 10000 && (this.page() + 1) * this.size < this.total());
  readonly start = computed(() => this.items().length ? this.page() * this.size + 1 : 0);
  readonly end = computed(() => this.items().length ? this.page() * this.size + this.items().length : 0);
  private subscription?: Subscription;
  private generation = 0;

  load(request: Observable<TradePage<T>>): void {
    this.clear();
    const generation = this.generation;
    this.loading.set(true);
    this.subscription = request.subscribe({
      next: result => {
        if (generation !== this.generation) return;
        this.items.set(result.items);
        this.page.set(result.page);
        this.total.set(result.totalElements);
        this.version.set(result.version);
        this.loading.set(false);
        this.loaded.set(true);
      },
      error: (error: unknown) => {
        if (generation !== this.generation) return;
        this.error.set(error instanceof TradeProblem ? error.message : 'The list could not be loaded. Try again.');
        this.loading.set(false);
      },
    });
  }

  clear(): void {
    this.generation++;
    this.subscription?.unsubscribe();
    this.subscription = undefined;
    this.items.set([]);
    this.page.set(0);
    this.total.set(0);
    this.version.set(null);
    this.loading.set(false);
    this.loaded.set(false);
    this.error.set('');
  }
}
