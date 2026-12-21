# MediCare | Hospital network and patient scheduling

[Hướng dẫn đọc code theo từng nút trong MediCare](DOC_CODE.md)

Java 17, Swing, MySQL and handwritten data structures. Synthetic classroom data only. This program does not diagnose real patients.

## Run on Windows

1. Open the repository root in VS Code. Put JDK 17 and MySQL Server 8.4 tools (mysqld.exe, mysql.exe, mysqladmin.exe) on PATH. Place MySQL Connector/J in lib/ as mysql-connector-j-9.7.0.jar. Create the lib directory if needed. The driver is ignored by Git.
2. Double-click **Start.bat**. The launcher compiles src/, opens a private MySQL instance on 127.0.0.1 port 33317 and shuts it down after the Java app exits. Keep the launcher window open. Close the Swing window normally. Do not start two copies.
3. Select **Continue** to resume the saved session or **Reset demo** for a fresh presentation. Confirming reset replaces all five hospitals' saved visits, patient profiles, history, doctor assignments, inventory and bed occupancy. The simulated clock starts running at current Windows time. Cancel returns to the startup choices. A first launch creates the same sample data.
4. Select Central and click OK. Use Switch hospital to change sites without resetting. No staff password is required. The demo begins with five fictional waiting patients, 150 doctors, 150 beds and stock for the FEFO scenarios.
5. Use Start.bat for the integrated application. Running Main from the editor alone does not start the private MySQL process.

The launch script uses .mysql-demo/ only. It leaves Windows service MySQL80 and its databases untouched. This directory contains local credentials and data. Do not copy it into a submission or put it in Git. If the console was closed abruptly, check for an existing instance on port 33317 before retrying. Stop only the private instance using mysqladmin.exe with its .mysql-demo/admin.cnf defaults file. Do not terminate the system service.

## Patient profiles

Choose Male, Female or Unknown at registration. Unknown is the default and replaces older Other and Unspecified values on load. In Patient records, select a row and click Edit patient to update the shared name, birth date, optional CCCD, gender, phone or address. A CCCD must be unique and have 12 digits. Editing keeps the patient ID, queue position and visit history intact across hospitals.

### Unidentified emergency arrivals

1. In New patient, check **Unidentified patient**. Select the department and Critical or Emergency. The app generates a temporary name and leaves the date of birth unknown.
2. In Patient queue or Patient records, open **Edit patient**. Clear **Unidentified patient** to enter the patient's identity. A CCCD matching a local record opens a merge confirmation. While the box is checked, personal fields stay locked. In the queue you can still edit symptoms and department, and choose Critical or Emergency.
3. For an existing local patient without a CCCD, select the temporary row and use **Merge records**. Check the identity before confirming. If name and birth date were already saved on the new profile, enter the matching CCCD through **Edit patient**. A match at another site requires the exact CCCD, name and date of birth. The other site's activity remains private. Cancel leaves both records intact.
4. A confirmed merge keeps the existing profile, moves all visits and retires the temporary ID. It preserves queue position, assignments, pending medicine, beds and event history. Merging is blocked if both patients have active visits. There is no undo.

## Hospital visibility

- A site lists people registered there or received by transfer. After a transfer both sites retain their own events. The receiving team can see the current visit, including symptoms and outstanding care. The receiving site cannot browse activity recorded by the sending site.
- Doctor and medicine donors see their own aid events without patient names or visit IDs. The network view still shows idle counts and distances.
- For a first visit at another site, use New patient. Matching CCCD, name and birth date reuse an identity without importing past activity. The existing profile is retained. Contact changes in Edit patient apply to that identity wherever it has been seen. Merge choices are local.
- MySQL selects event IDs by hospital when a site opens. New activity is checked by hospital in memory. The global checkpoint is still needed for transfers, one active visit per patient and the shared clock. Anyone using this classroom demo can switch hospitals. This is display filtering, not database access control.

## Demo walk-through

- Under Central → Patient queue → General Medicine, V3 and V5 lead. Search or filter to show the view changes without changing the next patient. Select a waiting visit and open Edit Patient to view arrival and edit the profile, symptoms, department and priority in one form. Cancel discards the edits. A department correction opens the receiving queue and preserves the original ticket. Changing priority starts a new tie-break time at that level. For an existing patient use Patient records → Register returning patient.
- Call next twice. A third call reports no local doctor and preserves the queue. Click Doctor aid. Open Doctor network and inspect the roster. Choose H03 to see H01 → H02 → H03 at 7 km.
- In Examinations select a visit and Complete exam → Grey Mist Fever. Central initially holds 12 Febrinol units and this fictional prescription needs 20. In Care click Retry & request medicine. Riverside supplies exactly 8 on a fresh demo. Check Activity history. A borrowed doctor returns on exam completion.
- Use Mark absent and No-shows → Return to queue. The app opens the correct department and selects the returning patient. Refer to department completes the current segment and starts a fresh queue time. The destination queue opens with the referred visit selected. Transfer Hospital sends a waiting visit to the nearest eligible hospital.
- Complete an exam with Hollow Stomach Disorder for a two-day admission. Inspect Beds & pharmacy. Edit time directly in the top bar, advance three days, check the freed bed and discharge record. Set Pause to freeze a scenario. The clock cannot rewind over processed activity. It never changes Windows time.
- Sort Activity history by newest, oldest or patient ID. Sort the pharmacy by medicine ID, lowest stock or nearest expiry. Doctor network also shows the route with the fewest roads. A freed bed joins the end of the free-bed queue.
- A rejected form reopens with the entered values. Cancel in Switch hospital returns to the current site.
- Close and reopen with Start.bat. Patient records and Activity history are scoped to the selected hospital. Queues, inventory and 30 beds per hospital are separate. Departments within one hospital share its beds.

## Checks

Run from the root in PowerShell. The test runner uses only the JDK.

~~~powershell
.\Test.bat
.\Test.bat core
.\Start.bat -Verify
.\Start.bat -Preview
powershell.exe -NoProfile -ExecutionPolicy Bypass -File scripts\Bench.ps1
~~~

- Test.bat runs all main-based assertions, including cross-module cases. core, network and resources can also run independently.
- See [workflow checks and reproduced bugs](docs/benchmarks/Workflow-QA.md) for the diagnosis matrix, mixed sequences, transfer and recovery tests.
- Verify checks recovery and stale-write protection against medicare_check on the private server. The app uses medicare_demo. Preview renders all eight pages using synthetic in-memory data to build/page0.png through build/page7.png.
- Benchmark outputs and caveats are in [docs/benchmarks](docs/benchmarks/README.md). The tests and benchmarks are separate from the GUI.

## Implementation boundaries

See [requirements](PROJECT_SPECIFICATION.md), [API contracts](ARCHITECTURE.md). src/medicare/app/Clinic.java coordinates services. Session saves one versioned snapshot and appended activity rows in a MySQL transaction. The SQL schema lives in sql/schema.sql. Mutable entities are stored in the checkpoint, so individual patient tables are not queryable. Checkpoint cost grows with total saved data. SQL does not choose priorities or routes.

This is a single-PC course demo. Writes are synchronous on Swing's event thread. Large checkpoints can make the interface pause. Test algorithms separately from UI latency. Do not enter real health records.
