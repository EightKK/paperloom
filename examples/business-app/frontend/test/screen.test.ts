import { describe, expect, it } from 'vitest';
import { SCREENS, screenOf, screensFor, screenUrl } from '../src/screen.js';
import { parseRoute, routeToSearch } from '../src/shopfloor/route.js';

describe('画面の指定', () => {
  it('screen で画面を選び、知らない値は帳票の見本にする', () => {
    expect(screenOf('?screen=labels')).toBe('labels');
    expect(screenOf('?screen=shopfloor&view=monitor')).toBe('shopfloor');
    expect(screenOf('?form=itemLabel&version=1&dataset=batch')).toBe('samples');
    expect(screenOf('?screen=unknown')).toBe('samples');
    expect(screenOf(screenUrl('labels'))).toBe('labels');
  });

  it('静的な置き場では、サーバが要る画面を出さず、指定されても帳票の見本にする', () => {
    expect(screensFor(true).map((entry) => entry.id)).toEqual(['samples']);
    expect(screensFor(false)).toBe(SCREENS);
    expect(screenOf('?screen=labels', true)).toBe('samples');
    expect(screenOf('?screen=shopfloor&view=monitor', true)).toBe('samples');
  });

  it('製造現場のモニタの指定を URL にして、読み戻せる', () => {
    const route = parseRoute(
      '?screen=shopfloor&view=monitor&order=MO-2612-0418&doc=instruction&op=current&fit=width&interval=8',
    );
    expect(route).toEqual({
      view: 'monitor',
      orderNo: 'MO-2612-0418',
      doc: 'instruction',
      op: 'current',
      fit: 'width',
      interval: 8,
    });
    const search = routeToSearch(route);
    expect(screenOf(search)).toBe('shopfloor');
    expect(parseRoute(search)).toEqual(route);
  });

  it('知らない値は、既定の値にする', () => {
    const route = parseRoute('?doc=unknown&op=-3&interval=abc');
    expect(route.doc).toBe('traveler');
    expect(route.op).toBe('current');
    expect(route.interval).toBe(12);
  });
});
