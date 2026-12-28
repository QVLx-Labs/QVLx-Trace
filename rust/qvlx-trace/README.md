# qvlx-trace

`#[requirements(...)]` marks Rust items with the requirements they implement,
for traceability review in the [QVLx Trace](../../README.md) plugin for
RustRover and IntelliJ IDEA with the Rust plugin.

The attribute has no dependencies. It checks its arguments at compile time and
returns the item unchanged, so it adds nothing to the build output.

```toml
[dependencies]
qvlx-trace = { git = "https://github.com/QVLx-Labs/QVLx-Trace", rev = "<reviewed commit>" }
```

```rust
use qvlx_trace::requirements;

#[requirements(
    value = "QVLX-SRS-001",
    jira_urls = "https://qvlx.atlassian.net/browse/KAN-9",
    description = "Converts static pressure to barometric altitude",
    classification = "A"
)]
pub fn calculate_altitude(pressure: f64, temperature: f64) -> f64 {
    let _ = (pressure, temperature);
    0.0
}
```

| Argument         | Value                                   |
|------------------|-----------------------------------------|
| positional       | requirement ID strings, before any key  |
| `value`          | a string or an array of strings         |
| `jira_urls`      | a string or an array of strings         |
| `description`    | a string: the implementation rationale  |
| `classification` | a string, such as a DO-178C level       |

Only string and raw string literals are accepted, because QVLx Trace reads
markers from source without expanding macros. Policy checks, such as valid
classifications or required Jira links, are reported by the QVLx Trace
inspection in the IDE. Crates that cannot take a dependency can start a
doc-comment line with `@requirements(...)` instead; QVLx Trace reads it the
same way, but the compiler does not check it.

The minimum supported Rust version is 1.56.

Run the crate and example tests from the repository root:

```bash
cargo test --manifest-path rust/Cargo.toml --workspace
```

Licensed under the Apache License, Version 2.0.
