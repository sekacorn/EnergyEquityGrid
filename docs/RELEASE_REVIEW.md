# Release and deployment review

Use a separate record for each release and organization. Keep the reviewer, build identifier, applicable requirements, dated test results, exceptions, owner and retest date in a private register. This guide supports assessment. Certification and legal applicability require separate review.

## Application checks

- Run the privacy page using a keyboard at phone width. Confirm the review step, Escape, focus return and error announcements. Review a map or chart with a nonvisual alternative. With two synthetic accounts check exports, consent changes and denial of access to another account.
- The daily cleanup runs at 02:00 UTC. Review the policy before enabling it. Check expired sessions after 90 days, audit entries after two years and disabled accounts with requests older than 30 days. Document any holds, old upload identifiers, backups and downstream retained records separately. Verify deletion effects on restored data.
- The shared Flyway V4 index definitions no longer rely on a time-dependent predicate. Back up before upgrading. If your installation has an independently patched V4, have a DBA compare the history, indexes and migration checksums with both services. Do not blindly repair the migration history.
- Check that a second account using the same room name cannot see the first account’s notes. Verify token expiry, approved origins and clearing on exit. The room is private to one account. Rehearse a lost account and verify revocation, incident notification and recovery. Check the demonstration flag and verify the provenance of any supplied weights. Treat all results as demonstrations until the model and inputs are independently validated.

## Section 508 and WCAG 2.1 AA

For [Section 508](https://www.access-board.gov/ict/) procurement, confirm which US federal ICT requirements apply to the software, support and documentation. Record applicability separately from the [WCAG 2.1 AA](https://www.w3.org/TR/WCAG21/#conformance-reqs) web target. Use synthetic records and test complete workflows in each role, including errors and recovery.

1. Navigate using Tab, Shift+Tab, Enter, Space and Escape. Verify order, visible focus, bypass navigation, dialogs and focus restoration.
2. With a screen reader, verify names, roles, headings, errors, status changes and alternatives to visual output. Check any exported documents separately.
3. Check normal text contrast of at least 4.5 to 1 and large text and essential control boundaries at least 3 to 1 where required. Check non-color cues, forced colors, reduced motion, text spacing, 200% text enlargement and reflow at 320 CSS pixels.
4. Record results per applicable criterion with browser and assistive technology versions. Repeat after fixes. Automated checks sample only part of the criteria. Prepare an accessibility conformance report from verified evidence when requested.

## GDPR decisions

Assess [GDPR](https://eur-lex.europa.eu/eli/reg/2016/679/oj/eng) territorial scope, controller and processor roles and transfers before collection. Inventory each field, purpose, recipient, lawful basis, retention limit and disposal method. Assess Article 9 conditions for special categories and whether high risk requires a data protection impact assessment. Agree processor terms and publish an accessible local notice with a private contact before intake.

Use consent only when appropriate. Record its version and purpose and make withdrawal as easy as giving it. Verify requesters proportionately. Test access, correction, restriction, objection, portability and erasure as applicable. Check downstream copies and record lawful exceptions. Respond within one month unless a permitted extension applies and notify the requester within the first month. Restrict backup access and reapply approved deletions after restoration.

For personal data breaches, document the assessment. Processors must notify the controller without undue delay. Controllers must notify the competent authority without undue delay and where feasible within 72 hours of awareness unless risk is unlikely. Inform affected people without undue delay where high risk requires it. Check product reporting separately.

## NIST CSF 2.0

Use these [six functions](https://www.nist.gov/cyberframework/faqs) to record the current state, desired outcome and gaps. Assign actual owners before launch.

| Function | Responsible role | Evidence to maintain |
| --- | --- | --- |
| Govern | Program director | Scope, accountable staff, risk tolerances, vendor obligations and exception approvals |
| Identify | System owner | Data flows, software inventory, external services and ranked risks |
| Protect | Administrator | Least privilege review, access removal, encryption and tested secure configuration |
| Detect | Operator | Redacted alert for abnormal access, failed backups or dependency changes and evidence someone received it |
| Respond | Incident lead | Exercise containment, contact escalation, disclosure and user notification with a synthetic incident |
| Recover | Recovery lead | Isolated restore, integrity and permission checks, measured downtime and data loss against agreed targets |

## EU Cyber Resilience Act and release operations

Document the [distribution model](https://digital-strategy.ec.europa.eu/en/policies/cra-open-source). Assess whether distribution is commercially in scope, whether a legal entity qualifies as an open-source software steward or whether the organization is solely an internal operator. Reassess changes in funding, branding, integration or distribution. Apply the relevant [CRA obligations](https://eur-lex.europa.eu/eli/reg/2024/2847/oj/eng) before release.

- The [component review](../.github/workflows/component-review.yml) collects a source CycloneDX inventory and checks advisory matches on changes and weekly. Retrieve the artifact within 30 days. Investigate warnings privately with `grype sbom:source.cdx.json`. A successful job can include findings. Compare the inventory to resolved packages, images and the shipped build. Archive the final SBOM with release evidence.
- Assign a release owner and backup. Publish and test a private vulnerability contact. Acknowledge reports, assess affected versions and exposure, coordinate upstream fixes, test patches and rollback, and communicate mitigations. Do not publish secrets or personal records. Block release for unacceptable risk.
- Record the support period, secure defaults, update delivery and integrity checks. Preserve threat assessment, technical documentation, test results and any required conformity assessment, declaration and marking.
- For in-scope manufacturers, [reporting](https://digital-strategy.ec.europa.eu/en/policies/cra-reporting) applies from 11 September 2026. For actively exploited vulnerabilities or severe incidents affecting product security, use the EU Single Reporting Platform without undue delay. Early warning is due within 24 hours of awareness and notification within 72 hours. Final vulnerability reports are due within 14 days of a corrective measure becoming available, and final incident reports within one month of notification. Assess steward duties separately. Most remaining provisions apply from 11 December 2027 subject to transition rules.
