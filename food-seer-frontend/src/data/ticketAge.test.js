import { formatAge, formatMinutes, ticketLevel } from './ticketAge';

describe('ticketLevel', () => {
  test('ok below amber, amber from amber, red from red', () => {
    expect(ticketLevel(9 * 60000 + 59999, 10, 20)).toBe('ok');
    expect(ticketLevel(10 * 60000, 10, 20)).toBe('amber');
    expect(ticketLevel(19 * 60000 + 59999, 10, 20)).toBe('amber');
    expect(ticketLevel(20 * 60000, 10, 20)).toBe('red');
  });
});

describe('formatAge', () => {
  test('minutes and seconds, hours past an hour', () => {
    expect(formatAge(0)).toBe('0:00');
    expect(formatAge(247000)).toBe('4:07');
    expect(formatAge(3729000)).toBe('1:02:09');
    expect(formatAge(-5000)).toBe('0:00');
  });
});

describe('formatMinutes', () => {
  test('rounds seconds to minutes, dash for none', () => {
    expect(formatMinutes(2051)).toBe('34 min');
    expect(formatMinutes(null)).toBe('—');
  });
});
