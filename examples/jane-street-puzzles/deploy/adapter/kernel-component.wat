(module
  (import "kernel" "checksum" (func $checksum (param f64 f64) (result f64)))
  (memory (export "memory") 1)
  (func (export "kiso:jane-street-kernels/checksum@0.1.0#calculate")
    (param $x f64) (param $y f64) (result f64)
    local.get $x
    local.get $y
    call $checksum)
  (func (export "cabi_post_kiso:jane-street-kernels/checksum@0.1.0#calculate")
    (param f64))
  (func (export "cabi_realloc") (param i32 i32 i32 i32) (result i32)
    i32.const 0)
  (func (export "_initialize")))
