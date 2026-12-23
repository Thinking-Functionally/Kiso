import * as jax from '@jax-js/jax';

/**
 * Minimal npm boundary for the Kiso wrapper.
 *
 * Kiso currently resolves `:require` namespaces to Kiso/relative modules and
 * does not accept string npm module specs such as ["@jax-js/jax" :as jax].
 * This file intentionally contains no ownership, conversion, or policy logic:
 * it only exposes stable module handles that wrapper `.cljs` files can import.
 */
export const raw = jax;
export const numpy = jax.numpy;
export const numpyLinalg = jax.numpy.linalg;
export const numpyFft = jax.numpy.fft;
export const nn = jax.nn;
export const random = jax.random;
export const lax = jax.lax;
export const profiler = jax.profiler;

export const init = jax.init;
export const defaultDevice = jax.defaultDevice;
export const devicePut = jax.devicePut;
export const devices = jax.devices;
export const blockUntilReady = jax.blockUntilReady;
export const grad = jax.grad;
export const valueAndGrad = jax.valueAndGrad;
export const jit = jax.jit;
export const vmap = jax.vmap;
export const jvp = jax.jvp;
export const vjp = jax.vjp;
export const jacfwd = jax.jacfwd;
export const jacrev = jax.jacrev;
export const hessian = jax.hessian;
