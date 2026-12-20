# Workflow regression checks

20 December 2026 · Windows · Java 17 · Synthetic data

All 15 test classes passed. The independent core, network and resources runs also passed, along with the Swing and MySQL checks.

Run the following commands from the repository root. The first uses Java assertions. The last two also need the dependencies listed in the [setup guide](../../README.md).

~~~powershell
.\Test.bat all
.\Start.bat -Preview
.\Start.bat -Verify
~~~

## Reproduced issues and fixes

| Trigger | Observed failure before the fix | Regression check |
|---|---|---|
| Open P1's history after P4 registers with “Follow up P1 note” | P4's event appeared in P1's history | DemoCheck checks the patient ID on every row, then searches free text to find P4 |
| Reuse a visit after a failed request for medicine | Stock fell while the live prescription stayed pending | retryAfterRollback checks that the prescription closes and a second retry cannot debit stock |
| Cancel a visit using an old reference after a rollback | The ticket disappeared while the live visit stayed in the waiting state | staleQueueAction checks the rejected action and the original ticket |
| Refer an active exam to a nonexistent department | The doctor was released before input validation | invalidReferral checks the assignment and exam state |
| Load a truncated checkpoint | Some live modules were replaced before the read failed | damagedSnapshot checks the old queue and the available doctors |
| Read a negative patient, visit or event count | A negative count was treated as zero | ReceptionTest tries all three fields and expects an I/O error |
| Expire 2,147,483,648 units over two separate imports | The cumulative discard counter became negative | cumulativeExpiry verifies the 64-bit value before and after a reload |

The first issue was reproduced through Swing. The other six use service calls, malformed data or extreme quantities. The original GUI already constrains some of those inputs.

## Coverage

- **125 diagnosis cases.** For every hospital, department and diagnosis, supply exactly the prescription, start an exam before the 22:00 shift change, finish it on the next shift, verify the stock and bed, reload and register the patient again after closure.
- **10,000 mixed steps.** WorkflowTest runs five fixed random seeds with 2,000 steps each. Every 40th step reloads a checkpoint into a new clinic, for 250 in-memory reloads. After each step it checks ticket order and ownership, active exams and doctor assignments, beds and waitlists, care status and nonnegative stock.
- **Capacity and aid.** Fill 150 beds and attempt to transfer patient 151. Free one bed at H05, transfer the patient, obtain medicine from H02 and advance to discharge. Other checks cover all on-duty doctors busy in one department across five hospitals and a multi-item shortage with no eligible supplier for one item.
- **Swing.** Render eight screens. Use buttons, table selections and dialogs for registration, filtering, priority changes, doctor aid, exams, referrals, transfers, no-shows, stock, clock changes, discharge and history. Include a cancelled form, invalid leap date, zero quantity and duplicate active visit.
- **MySQL.** Verify sign-in and rejection, reopen a saved exam, check its doctor, clock, inventory and event count, and reject a stale writer in the separate medicare_check schema.

The mixed steps sample many sequences. They do not exhaust all inputs, simulate power loss or exercise multiple simultaneous users. The Swing run uses an in-memory session. The MySQL run checks persistence independently.
