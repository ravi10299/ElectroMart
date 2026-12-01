import { Subject } from 'rxjs';
import { describe, expect, it } from 'vitest';
import { TradeList } from './trade-list';
import { TradePage } from './trade.models';

describe('Trade page request ordering', () => {
  it('prevents a previous route or page response from restoring stale rows', () => {
    const old = new Subject<TradePage<string>>();
    const next = new Subject<TradePage<string>>();
    const list = new TradeList<string>();
    list.load(old);
    list.load(next);
    next.next({ items: ['new'], page: 1, size: 20, totalElements: 21, version: '2' });
    old.next({ items: ['old'], page: 0, size: 20, totalElements: 1, version: '1' });
    expect(list.items()).toEqual(['new']);
    expect(list.page()).toBe(1);
    expect(list.hasNext()).toBe(false);
    expect(list.loaded()).toBe(true);
    list.clear();
    next.next({ items: ['late'], page: 1, size: 20, totalElements: 21, version: '2' });
    expect(list.items()).toEqual([]);
    expect(list.loaded()).toBe(false);
  });
});
