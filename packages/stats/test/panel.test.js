import { describe, expect, it } from 'vitest';
import { clj_to_js, keyword } from '@thinking-functionally/kiso/runtime';
import { read_csv } from '../src/stats/data.cljs';
import {
  balanced_panel_p, first_difference, panel_groups, panel_order, within,
} from '../src/stats/panel.cljs';

const ds = () => read_csv(`id,t,x,y
a,2,3,4
a,1,1,2
b,1,5,8
b,2,9,10
`);

describe('stats.panel', () => {
  it('groups and orders panel rows by entity, then time', () => {
    const data = ds();
    expect(clj_to_js(panel_order(data, keyword('id'), keyword('t')))).toEqual([1, 0, 2, 3]);
    expect(clj_to_js(panel_groups(data, keyword('id'), keyword('t')))).toEqual([
      ['a', [1, 0]],
      ['b', [2, 3]],
    ]);
    expect(balanced_panel_p(data, keyword('id'), keyword('t'))).toBe(true);
  });

  it('matches R within demeaning and entity first differences', () => {
    const data = ds();
    const demeaned = within(data, keyword('x'), keyword('id'));
    expect(clj_to_js(demeaned)).toEqual([1, -1, -2, 2]);
    const changes = first_difference(data, keyword('x'), keyword('id'), keyword('t'));
    expect(clj_to_js(changes)).toEqual([2, null, null, 4]);
  });

  it('rejects invalid keys and detects unbalanced panels', () => {
    expect(balanced_panel_p(
      read_csv('id,t,x\na,1,1\na,2,2\nb,1,3\n'),
      keyword('id'),
      keyword('t'),
    )).toBe(false);
    expect(() => panel_order(
      read_csv('id,t,x\na,1,1\na,1,2\n'),
      keyword('id'),
      keyword('t'),
    )).toThrow(/duplicate panel key/);
    expect(() => within(
      read_csv('id,x\nNA,1\na,2\n'),
      keyword('x'),
      keyword('id'),
    )).toThrow(/entity IDs/);
  });
});
