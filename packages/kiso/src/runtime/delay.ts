/** `delay`: evaluates its body once, on the first `deref`/`force`. */
export class Delay {
  realized = false;
  private value: unknown = null;
  constructor(private thunk: (() => unknown) | null) {}
  deref(): unknown {
    if (this.thunk !== null) {
      this.value = this.thunk();
      this.thunk = null;
      this.realized = true;
    }
    return this.value;
  }
}
