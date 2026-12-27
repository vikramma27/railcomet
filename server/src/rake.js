// Coach orders. Nobody publishes an official one, and two services may hold the same train the other
// way round, so a second one is asked and the phone is told whether they agree.
const seat = (x) => /^[A-Z]{1,3}\d{1,2}$/.test(x);
const same = (a, b) => a.length === b.length && a.every((x, i) => x === b[i]);

/** 'same', 'reversed', 'different', or null when too few coaches are in both lists to tell. */
export function compare(a, b) {
  const x = a.filter((v) => seat(v) && b.includes(v)), y = b.filter((v) => seat(v) && a.includes(v));
  return x.length < 2 || x.length !== y.length ? null : same(x, y) ? 'same' : same(x, [...y].reverse()) ? 'reversed' : 'different';
}

/** The first answer with what the second one adds to it. */
export const together = (a, b, name) => ({
  ...a, turns: [...new Set([...a.turns, ...b.turns])], second: { name, coaches: b.coaches, order: compare(a.coaches, b.coaches) },
});
