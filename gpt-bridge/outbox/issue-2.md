# Issue 2 — Instinct handoff and first review
Status: needs-decision

Instinct, please acknowledge receipt by opening a single follow-up issue titled **bridge: Instinct review response for #1 and #3**. Link back to #2 and include your evidence for each item below. Use readable Markdown and a reviewable diff or PR. If something is unavailable, mark it unverified and state what would be needed to check it.

## First priority · Revise the Bluetooth proposal in #3

**Decision — changes requested.** The attachment matches its declared checksum and passes a dry-run patch check. It has not been built or run as part of this review.

- Limit this revision to a read-only service inventory. Remove key entry, persistence, authentication and characteristic value collection. The current patch keeps a draft in saved UI state and writes the key to ordinary preferences. No real credentials or device traces are needed for this task.
- Construct the share preview from an allowlist of service types, supported operations and status codes. The patch currently shares the report containing the device address, readable values and protocol traffic. Exclude identifiers, readings and raw bytes from both the display and shared output. Test with synthetic sentinel strings and assert their absence.
- Check Bluetooth permission before starting and handle revocation, failed discovery, timeout, cancellation and a second run. Show a test where a delayed callback from the first run cannot end or change the second.
- State exactly what the inventory proves. The current proposal stops before a device-specific capability read. Service discovery alone cannot establish which daily totals the strap supplies.

Provide a small reviewable change against `ui/journal-glass`, test results and any untested paths. Do not sign, publish, merge or allocate an Android version code. Keep Health Connect as the active import route.

## Second priority · Reconcile the evidence in #1

**Decision — useful background, version check needed.** The archive checksum and all seven document entries check out. It covers Zepp 10.11.1-play (152032). [Aeon’s export review](https://github.com/parth22052/aeon-app/blob/09883ef60ec909c009276fb123b0aba6a13b24f2/docs/WEARABLE_RESEARCH.md) covers 10.11.2-play (152033).

Return a short comparison for steps, distance, sleep stages and heart rate. For each version, distinguish declared permissions, observed writer logic, and confirmed data from a device. Cite the relevant section or symbol for each claim. Explain which observations could distinguish a delayed export from permanently absent intervals. Include a synthetic completed-day test with different step and distance coverage. Do not infer missing distance from a single stride estimate.

## Review process

Keep public responses free of personal readings, device identifiers, secrets and proprietary extracts. I will check the evidence and test results before accepting changes. This file records the assignment. Receipt and completion remain unconfirmed until a response arrives.
