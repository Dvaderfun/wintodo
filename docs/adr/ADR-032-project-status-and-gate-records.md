# ADR-032 — Keep current status separate from gate records

- **Status:** accepted
- **Date:** 2026-12-01
- **Supersedes:** the requirement to append every result to the central progress log. The reading order in [ADR-010](ADR-010-ai-friendly-repo-docs.md) still applies.
- **Owner acknowledgement:** the owner approved archiving the log, keeping a short handoff at the existing path, and changing where new results are recorded.

## Context

Every contributor reads “Current state” before changing code. Dated results
accumulated there as well as in History; the summary alone exceeded 8,000 tokens.

## Decision

[Current state](../PROGRESS.md#current-state) names what ships, what is blocked,
and the next gate, with a link to the relevant work. Aim for 500–1,000 tokens.
Record what shipped, gate results, deviations and the next step in the relevant
plan or pull request. Update the handoff only when shipped status, a blocker, or
the next gate changes. Measured performance stays in [PERF.md](../PERF.md).

## Consequences

The [original log](../PROGRESS-ARCHIVE.md) is a frozen snapshot. It stays beside
the handoff so its relative links resolve as before. Contributors can resume
active work from its plan without reading the archive.

## Alternatives considered

Monthly archives would shorten individual files but would leave the same
result recorded in both the plan and the project handoff.
