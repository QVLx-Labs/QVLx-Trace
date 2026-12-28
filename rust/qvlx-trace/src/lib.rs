//! `#[requirements(...)]`: requirement trace markers for the QVLx Trace IDE plugin.
//!
//! The attribute records which requirements an item implements. It validates its
//! arguments at compile time and returns the annotated item unchanged, so it adds
//! no code, no runtime cost, and no dependencies to the crate that uses it.
//! QVLx Trace reads the markers from source in RustRover and IntelliJ IDEA with
//! the Rust plugin; nothing is recorded in the compiled binary.
//!
//! ```
//! use qvlx_trace::requirements;
//!
//! #[requirements(
//!     value = ["QVLX-SRS-004", "QVLX-SRS-005"],
//!     jira_urls = "https://example.atlassian.net/browse/KAN-7",
//!     description = "Rejects out-of-range sensor readings",
//!     classification = "A",
//! )]
//! pub fn validate_sensor_data(readings: &[f64]) -> bool {
//!     readings.iter().all(|r| r.is_finite())
//! }
//!
//! assert!(validate_sensor_data(&[1.0, 2.0]));
//! ```
//!
//! # Arguments
//!
//! | Argument         | Value                                    |
//! |------------------|------------------------------------------|
//! | positional       | requirement ID strings, before any key   |
//! | `value`          | a string or an array of strings          |
//! | `jira_urls`      | a string or an array of strings          |
//! | `description`    | a string: the implementation rationale   |
//! | `classification` | a string, such as a DO-178C level        |
//!
//! Only string and raw string literals are accepted, because QVLx Trace reads
//! markers without expanding macros or evaluating constants. Whether a value is
//! valid for the project's evidence policy (classification labels, Jira links,
//! required rationale) is checked by the QVLx Trace inspection in the IDE.
//!
//! ```compile_fail
//! use qvlx_trace::requirements;
//!
//! const ID: &str = "QVLX-SRS-001";
//!
//! #[requirements(value = ID)]
//! pub fn calculate_altitude() {}
//! ```
//!
//! ```compile_fail
//! use qvlx_trace::requirements;
//!
//! #[requirements(value = "QVLX-SRS-001", jiraUrls = "https://example.atlassian.net/browse/KAN-9")]
//! pub fn calculate_altitude() {}
//! ```
//!
//! ```compile_fail
//! use qvlx_trace::requirements;
//!
//! #[requirements(description = "Barometric model", "QVLX-SRS-001")]
//! pub fn calculate_altitude() {}
//! ```
//!
//! ```compile_fail
//! use qvlx_trace::requirements;
//!
//! #[requirements(description = ["one", "two"])]
//! pub fn calculate_altitude() {}
//! ```
//!
//! # Where markers are traced
//!
//! QVLx Trace traces functions, methods (including trait items and trait impl
//! methods), structs, enums, unions, traits, constants, and statics. Markers on
//! other items, such as modules, `impl` blocks, and `use` declarations, compile but
//! are reported by the IDE inspection because they are not traced.
//!
//! The attribute may also be written as `#[qvlx_trace::requirements(...)]`. Crates
//! that cannot take a dependency can use the equivalent doc-comment form, which
//! QVLx Trace reads the same way but the compiler does not check:
//!
//! ```
//! /// Converts static pressure to altitude.
//! ///
//! /// @requirements("QVLX-SRS-001", classification = "A")
//! pub fn calculate_altitude() {}
//! ```

#![forbid(unsafe_code)]

extern crate proc_macro;

use proc_macro::{Delimiter, Group, Ident, Literal, Punct, Spacing, Span, TokenStream, TokenTree};

const KEYS: [&str; 4] = ["value", "jira_urls", "description", "classification"];
const LIST_KEYS: [&str; 2] = ["value", "jira_urls"];

/// Marks the annotated item as implementing the listed requirements.
///
/// See the [crate documentation](crate) for the accepted arguments.
#[proc_macro_attribute]
pub fn requirements(args: TokenStream, item: TokenStream) -> TokenStream {
    let mut output: TokenStream = validate(args)
        .into_iter()
        .flat_map(|(message, span)| compile_error(&message, span))
        .collect();
    output.extend(item);
    output
}

type Error = (String, Span);

fn validate(args: TokenStream) -> Vec<Error> {
    let tokens = flatten(args);
    let mut errors = Vec::new();
    let mut seen: Vec<&str> = Vec::new();
    let mut positional = false;
    let mut keyed = false;
    let mut i = 0;
    while i < tokens.len() {
        match &tokens[i] {
            TokenTree::Literal(literal) if is_string(literal) => {
                if keyed {
                    errors.push((
                        "Positional requirement IDs must come before key = value arguments".to_string(),
                        literal.span(),
                    ));
                } else {
                    positional = true;
                }
                i += 1;
            }
            TokenTree::Ident(ident) => {
                let name = ident.to_string();
                let name = name.trim_start_matches("r#");
                let key = KEYS.iter().copied().find(|key| *key == name);
                let value = tokens.get(i + 2);
                match key {
                    None => {
                        errors.push((unknown_key_message(name), ident.span()));
                        i = next_argument(&tokens, i);
                    }
                    Some(key) if !is_punct(tokens.get(i + 1), '=') || value.is_none() => {
                        errors.push((format!("Expected '{} = \"...\"'", key), ident.span()));
                        i = next_argument(&tokens, i);
                    }
                    Some(key) => {
                        let duplicate = seen.contains(&key) || (key == "value" && positional);
                        if duplicate {
                            errors.push((format!("Duplicate requirements key '{}'", key), ident.span()));
                        }
                        keyed = true;
                        let error_count = errors.len();
                        check_value(key, value.unwrap(), &mut errors);
                        if !duplicate && errors.len() == error_count {
                            seen.push(key);
                        }
                        i += 3;
                    }
                }
            }
            other => {
                errors.push((
                    "Expected a requirement ID string or a key = value argument".to_string(),
                    other.span(),
                ));
                i = next_argument(&tokens, i);
            }
        }
        if i < tokens.len() {
            if is_punct(tokens.get(i), ',') {
                i += 1;
            } else {
                errors.push((
                    "Expected ',' between requirements arguments".to_string(),
                    tokens[i].span(),
                ));
                i = next_argument(&tokens, i) + 1;
            }
        }
    }
    errors
}

fn check_value(key: &str, value: &TokenTree, errors: &mut Vec<Error>) {
    let list_key = LIST_KEYS.contains(&key);
    match value {
        TokenTree::Literal(literal) if is_string(literal) => {}
        TokenTree::Group(group) if group.delimiter() == Delimiter::Bracket && list_key => {
            for element in flatten(group.stream()) {
                let valid = match &element {
                    TokenTree::Literal(literal) => is_string(literal),
                    other => is_punct(Some(other), ','),
                };
                if !valid {
                    errors.push((format!("'{}' entries must be string literals", key), element.span()));
                }
            }
        }
        TokenTree::Group(group) if group.delimiter() == Delimiter::Bracket => {
            errors.push((format!("'{}' takes a single string literal", key), group.span()));
        }
        other => {
            let message = if list_key {
                format!("'{}' must be a string literal or an array of string literals", key)
            } else {
                format!("'{}' must be a string literal", key)
            };
            errors.push((message, other.span()));
        }
    }
}

fn unknown_key_message(key: &str) -> String {
    match key {
        "jiraUrls" => "Unknown requirements key 'jiraUrls'; use 'jira_urls' in Rust".to_string(),
        "level" => "'level' is not supported in Rust markers; use 'classification'".to_string(),
        _ => format!(
            "Unknown requirements key '{}'; expected {}",
            key,
            KEYS.join(", ")
        ),
    }
}

/// Removes invisible groups, such as a `$id:literal` forwarded by `macro_rules!`.
fn flatten(stream: TokenStream) -> Vec<TokenTree> {
    let mut tokens = Vec::new();
    for token in stream {
        match token {
            TokenTree::Group(group) if group.delimiter() == Delimiter::None => {
                tokens.extend(flatten(group.stream()));
            }
            other => tokens.push(other),
        }
    }
    tokens
}

fn next_argument(tokens: &[TokenTree], from: usize) -> usize {
    let mut i = from;
    while i < tokens.len() && !is_punct(tokens.get(i), ',') {
        i += 1;
    }
    i
}

fn is_punct(token: Option<&TokenTree>, ch: char) -> bool {
    matches!(token, Some(TokenTree::Punct(punct)) if punct.as_char() == ch)
}

/// String and raw string literals; byte, C, and suffixed strings are rejected.
fn is_string(literal: &Literal) -> bool {
    let text = literal.to_string();
    let body = text.trim_start_matches('r').trim_start_matches('#');
    (text.starts_with('"') || (text.starts_with('r') && body.starts_with('"')))
        && text.trim_end_matches('#').ends_with('"')
}

fn compile_error(message: &str, span: Span) -> TokenStream {
    let mut literal = Literal::string(message);
    literal.set_span(span);
    let mut arguments = Group::new(Delimiter::Parenthesis, TokenTree::Literal(literal).into());
    arguments.set_span(span);
    let tokens: Vec<TokenTree> = vec![
        Ident::new("compile_error", span).into(),
        Punct::new('!', Spacing::Alone).into(),
        arguments.into(),
        Punct::new(';', Spacing::Alone).into(),
    ];
    tokens
        .into_iter()
        .map(|mut token| {
            token.set_span(span);
            token
        })
        .collect()
}
