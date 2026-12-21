# MediCare | agreed project scope

A single operator uses the same PC and MySQL database to switch between five hospitals. The program demonstrates scheduling on synthetic data. Registration, call and finish are manual. Fees are assumed paid. No appointments. The hospital selector sets the active hospital. Cross-hospital actions are limited to transfers and aid. Patient identity is reused across visits. A hospital lists only patients it has received and only its own activity. Transfers share the active visit. Aid alone never adds a patient to the donor directory.

## Fixed fixtures

- H01 Central, H02 Riverside, H03 Green Valley, H04 Sunrise, H05 City. All names end in Hospital. Undirected km edges 1–2=4, 1–3=9, 2–3=3, 2–4=6, 2–5=8, 3–5=4, 4–5=2. No other direct edges.
- Every hospital uses D01 General Medicine, D02 Cardiology, D03 Neurology, D04 Pediatrics, D05 Orthopedics. Five predefined synthetic diagnoses per department, shared across hospitals. No hospital or department CRUD in final scope.
- Two doctors per department per shift per hospital, 150 total. Local time shifts [06:00,14:00), [14:00,22:00), [22:00,06:00). No absences. A busy doctor finishes even after shift end. Count completed consults per shift instance, including the date on which a night shift began.
- Each hospital has 30 shared, interchangeable beds and a separate inventory for 30 shared medicine names. No room or bed classes. Use fictional disease and medicine names, fixed quantities and fixed stay durations. No treatment recommendations.

## M1 | reception

1. Patient ID is generated. CCCD is optional and unique when present. Allow staff to edit name, date of birth, CCCD, gender (Male, Female or Unknown), phone and address without creating a visit. A visit stores symptoms, original arrival, current hospital and department, priority, timestamps and event history. Reuse the patient on later visits. Only one active examination queue per patient network-wide. Critical and Emergency arrivals may use a temporary ID without a name or birth date. Resolve the identity by editing the temporary profile or confirming a merge into an existing patient. Reject merges with two active visits.
2. One indexed min heap per hospital/department. Rank by level ascending, time of entry into the current level, then monotonic sequence. Levels 1 Critical, 2 Emergency, 3 Urgent, 4 Less Urgent, 5 Normal. Warn at 0, 5, 15, 30, 60 minutes respectively. Warnings never promote anyone. Only staff change level. A real change starts a new tie-break time and sequence. Reapplying the same level preserves order.
3. Search by ID/name and filter the display. Call Next always acts on the actual queue head. Find a doctor before removing anyone. If none exists, preserve the queue and alert staff, especially for levels 1–2. Never interrupt an exam. Record no-show, release the doctor if assigned, and requeue at return time. Allow cancellation and preserve history.
4. Wrong department before examination keeps original queue position by time within the level. Referral after an exam creates a new queue entry at referral time. Resource shortage allows aid or hospital transfer after destination eligibility is verified. Preserve original registration and the reason in all cases.

## M2 | doctors and network

Call Next selects the on-duty, idle doctor of that department with fewest completed cases this shift, then longest idle time, then lowest ID. Dijkstra uses all roads, including transit through ineligible hospitals. Among reachable eligible donors select the shortest route, then lowest ID. Return the full path and km. Exclude source. Staff trigger requests. Donors always agree and travel is instantaneous.

- Doctor aid requires at least two matching idle doctors on duty at the donor. Assign one to a single consultation and return immediately at completion or no-show. Prevent double assignment.
- Medicine aid needs one donor with the full missing usable quantity. Transfer exactly the shortage, retain expiry dates and record both sides. Never pool donors.
- Transfer only after checking the required department and resource at the destination. For inpatient transfer require a free bed. Move ownership once and log source, target and route.
- No route or eligible donor means no stock, doctor or patient movement. Keep pending state and allow retry.

## M3 | examination and resources

- Complete an exam with one diagnosis from the current department and a fixed synthetic prescription. Release the doctor on completion. Keep prescription and admission states separate so a missing item cannot discard an admission or trigger duplicate dispensing.
- Import name, positive quantity, expiry date. Merge matching medicine/expiry. FEFO chooses the earliest usable expiry first. Validate the entire prescription before consuming. If short, request only the deficit. Failed aid leaves the prescription pending and retryable.
- Selected diagnoses trigger automatic admission. Allocate a free shared bed or queue by priority if full. Start length of stay on actual allocation. Auto-discharge by earliest due event and immediately fill a freed bed from the waiting heap. No manual admission choice.
- One shared application clock, never change Windows time. Direct date/time entry, pause/resume, real-time reset when valid. Process due events chronologically through a jump, including new events created during the jump. Recompute shifts, waits, expired stock and bed availability. Persist clock and pending events across restart.

## Implementation defaults awaiting any later correction

Use local calendar dates, expiry usable through the printed date. Forbid moving behind committed events. Discharges at the same instant are processed in bed ID order. A freed bed joins the end of a FIFO queue and the bed empty for longest is assigned first. Inter-hospital waiting transfers retain current level time. For a referral close the prior examination segment and retain its history. A no-show returns with a new sequence. A transfer and a completed consultation must never leave a doctor busy by accident.

## Demo acceptance

1. H01 with two normal visits and two emergencies. Show FIFO, upgrade one normal, no change on same-level edit, filters, cancel and no-show return. Call twice then verify the third call waits. Show wrong-department versus referral order.
2. Show shortest H01 → H02 → H03 = 7 km over direct 9 km. Reject a donor with one idle doctor. Borrow from an eligible donor, complete one case and verify return. Repeat with no eligible donor.
3. Need 20 units, local stock 12. Request 8 from a single donor. Verify conservation and expiry order. Reject expired stock. Retry a pending order without double debit.
4. Fill 30 beds, queue two patients and jump across discharge and shift boundaries. Verify bed reuse, timestamps and no future discharge skipped.
5. Restart, select another hospital and verify history, stock, assignments, queues and hospital isolation.

## Submission

Working source, functional English Swing GUI, technical demo and about 20 English report pages excluding cover, contents, references and appendices. Explain choices, alternatives, time and space, experiments, limitations and results. Each member should explain the full system. Algorithm visualization is optional. UML and ER diagrams are not required.
