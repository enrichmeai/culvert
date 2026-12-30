# Changelog

All notable changes to the Culvert data pipeline framework. See [DEV_PROCESS.md](docs/framework-evolution/03-dev-process.md) for the sprint workflow.

## [Unreleased]

### Breaking
- **Java refuses an entity schema file with a blank name** (#300), as Python already did. An
  `entity`, field name, header or primary key made only of whitespace is blank, and for Java that
  now includes U+0085 (next line) and the no-break spaces (U+00A0, U+2007, U+202F). Such a file
  used to load, or failed with "names no field". It is now refused with Python's message. To fix
  it, give the entry a visible name: see [MIGRATION.md](MIGRATION.md). A blank `type` or
  `masking.strategy` of these characters was already refused and now says "must not be blank".
  Names that hold any non-whitespace character are unaffected, and so are `allowed` lists. Python
  is unchanged.

### Fixed
- **An entity schema file's `allowed` list reads the same in Python as in Java** (#293). Python now
  accepts a listed U+0085 (next line), which Java already did, and refuses the same entry with the
  same message as Java when the list holds one or a no-break space (U+00A0, U+2007, U+202F),
  including when it also has other errors. No list that was accepted is now refused. Java's reading of
  `allowed` is unchanged.

## [0.6.2] — 2026-11-16

A patch release for one fix. Nothing is breaking, and no library is new.
- **`data-pipeline-pdf-text`:** doubled letters such as "ff" and "ll" are no longer dropped in fonts
  that declare every glyph one em wide (#288). Java only.

### Fixed
- **`data-pipeline-pdf-text` keeps doubled letters in fonts that declare every glyph one em wide**
  (#288). PDFBox drops a character that sits within a third of the glyph's declared width of the
  same character, to undo text overprinted as fake bold. Bombay High Court judgments of 2019 to
  2024 use fonts that declare every glyph 1000 units wide, so the second letter of a real "ff" or
  "ll" was dropped: "offence" read "ofence", "allegations" read "alegations". The check now
  reaches at most a fifth of an em, measured from the text rendering matrix. Overprinted copies
  (under 0.05 em apart in 2,600 court PDFs) are still dropped. On that sample, 27 documents
  change: 16 Bombay judgments regain their doubled letters, and 11 others gain one to five
  characters. The cause was not ligature glyphs, as #288 first guessed: these fonts have none.
  Java only.

## [0.6.1] — 2026-10-25

A patch release for one fix. Nothing is breaking, and no library is new.
- **`data-pipeline-pdf-text`:** a PDF that uses public-key (certificate) encryption returns `null`
  instead of escaping as a `NoClassDefFoundError` (#279). Java only.

### Fixed
- **`PdfTextExtract.extract(byte[])` returns `null` for a PDF that uses public-key (certificate)
  encryption** (#279), where 0.6.0 let a `NoClassDefFoundError` escape. PDFBox needs BouncyCastle
  for such a PDF, and that dependency is optional; this module still does not add it, so the PDF
  is not decrypted. It is recorded as unreadable, the same as one protected by a user password.
  `NoClassDefFoundError` is the one `Error` caught: `StackOverflowError` and `OutOfMemoryError`
  still escape. Java only.

## [0.6.0] — 2026-10-19

A small release, for one new library. The highlights are below; the full list follows them.
- **New on Maven Central:** `com.enrichmeai.culvert:data-pipeline-pdf-text` (#275).
  `PdfTextExtract.extract(byte[])` turns a PDF into text with PDFBox 3.0.7, and returns `null`
  instead of throwing an exception. Java only.
- **Schema files:** a STRING field can list its allowed values (#259), in both languages.
- Nothing is breaking.

### Added
- **`com.enrichmeai.culvert:data-pipeline-pdf-text`** (Java, #275), a new module.
  `PdfTextExtract.extract(byte[])` turns a PDF into text with PDFBox 3.0.7 and never throws an
  exception. It returns `null` for a PDF with no text layer, such as a scanned one, and for input
  PDFBox cannot read: corrupt, truncated, not a PDF, or protected by a user password. Its only
  dependencies are `pdfbox` 3.0.7 and `slf4j-api`, so an application and a Dataflow job can run
  the same extraction. A PDF that uses public-key encryption still escapes as a
  `NoClassDefFoundError`, because PDFBox's BouncyCastle dependency is optional. Java only.
- **Allowed values on a STRING field** (#259), in both languages. A schema file's field can say
  `allowed: [A, I, C]`, and `SchemaField` carries it (`allowed()` in Java, `allowed` in Python;
  `withAllowed(List)` builds one in Java). `DataQualityTransform` flags any other value as the new
  `ViolationKind.NOT_ALLOWED`, comparing exactly. A blank value in a field that is not `REQUIRED`
  is no value and passes. The list is for STRING fields only, must be non-empty and may not repeat
  a value; a schema file is refused, naming the entry, otherwise. In the ODP loader the row is
  quarantined. The Java `SchemaField` record gains an eighth component; its six- and seven-argument
  constructors stay, so existing code compiles and behaves as before.

### Changed
- **`docs/CONTRACT.md` §3 describes the entity schema format the code reads** (#259): the schema
  file of `EntitySchemas` and `load_entity_schema`, with `type`, `required`, `classification`,
  `masking`, `range` and now `allowed`. It used to give a JSON Schema (`dtype`, `nullable`, `pii`,
  `pattern`, `formats`, `min_value`) that no Culvert code read or wrote.

## [0.5.0] — 2026-10-15

The W1 batch (the `wave:W1` issues). The highlights, in both languages, are below; the full list follows them.
- **Schema files.** An ODP's layout can now live in a schema file instead of code, and the ODP
  loader takes `--schemaUri`.
- **ODP loader fixes.** It reads INT64, FLOAT64 and BOOL cells as numbers and booleans, and it
  treats a blank cell in a required field as missing.
- **New in Python:**
  - a BigQuery `AuditEventPublisher` and the audit contract suite;
  - the whole `BlobStore` contract on `GcsBlobStore`;
  - the stage policy decorators;
  - `StageClaim`, with `data-pipeline-postgres` (`culvert[postgres]`) as its first library on
    the Python side.
- **New in Java:** readiness as a gate predicate.
- **New dependencies:** `data-pipeline-core` gains SnakeYAML 2.3 (Java) and PyYAML (Python).
- **Maven Central:** no library is new there.

### Changed

- **The Java `GcsBlobStore.openInput` sends an explicit `ifGenerationMatch`**, as the Python one
  does (#244). It already read the generation its metadata read saw: `blob.reader()` passes that
  generation as a selector, so a replaced object failed with a 404 rather than mixing versions. The
  read now carries the precondition as well, which GCS documents as failing with 412 once the object
  changes, and a missing or zero generation is refused (`IllegalStateException`) rather than read
  without one. No test here exercises the 412: the emulator the integration test uses
  (fake-gcs-server) ignores the precondition.

### Fixed
- **The ODP loader loaded a blank cell in a required field as `""`** (#255) unless the field
  was INT64, FLOAT64 or BOOL. A `customers` row with no `ssn` or `dob`, both required, loaded.
  A blank cell (empty, or only whitespace, non-breaking spaces included) in a `required: true`
  field of any type is now missing, so the row is quarantined as `MISSING_REQUIRED`, as the
  retired Python pipeline did. A blank cell in an optional field of another type still loads
  as `""`. **Rows that loaded before can now be quarantined** in the built-in entities' required
  fields: customers (`customer_id`, `first_name`, `last_name`, `ssn`, `dob`), accounts
  (`account_id`, `customer_id`), decision (`decision_id`, `customer_id`, `decision_code`,
  `decision_date`) and applications (`application_id`, `customer_id`, `application_date`,
  `status`), and in any schema file's required fields. A cell of non-breaking spaces only in an
  optional INT64, FLOAT64 or BOOL column is now NULL rather than a `TYPE_MISMATCH`.
- **The ODP loader quarantined every row with a value in an INT64, FLOAT64 or BOOL column**
  (#253). A CSV cell is text and validation checks those types against Java's number and
  boolean types, so `720` in the `decision` sample's `score` was a `TYPE_MISMATCH`, and so
  was an empty optional one: the `decision` and `applications` samples could not load a
  row with a score or an amount. The loader now reads such a cell as a number or a boolean
  before validation (`CsvCellTypes`):
  - a whole number (INT64), a finite decimal (FLOAT64) or `true`/`false` in any case (BOOL)
    loads as that value;
  - an empty cell is NULL, so a required field is quarantined as `MISSING_REQUIRED`;
  - anything else is quarantined as a `TYPE_MISMATCH` naming the value;
  - a field's `range` is now enforced on those columns.

  Other types, and empty cells in them, are unchanged. This is stricter than the retired
  Python pipeline, which accepted thousands separators and `1`/`0`/`yes`/`no` as booleans.
- **A Python Dataflow job without a template failed at start-up when its script parsed its command
  line with Beam's `PipelineOptions`** (as `PipelineOptions()` does by default). `BaseDataflowOperator`
  passed `streaming` as the string `"true"` or `"false"`, so the script received `--streaming=false`
  (or `=true`). Beam's `--streaming` is a flag, and its parser exits with status 2 on either. It is
  now a bool: `--streaming` for a streaming job, and nothing for a batch one. Flag options passed in
  `additional_params` must be Python bools for the same reason.
- **Dataflow template jobs failed with `apache-airflow-providers-google` 11.0.0 or later** (Airflow
  2.10.5's constraints pin 12.0.0). That release removed `DataflowCreatePythonJobOperator`, and
  `BaseDataflowOperator` imported it in one statement with the template operators, so all three
  became stubs that raise `ImportError`. Each is now imported on its own, and a Python job without
  a template runs through `BeamRunPythonPipelineOperator` on the Dataflow runner, its replacement,
  with the same 10-minute cancel timeout.
- **The DAG entrypoint in the orchestration README failed to load.** It passed the `SystemConfig`
  from `load_system_config()` (called without its required path) to `create_dags`, which wanted a
  dict, and Airflow's safe mode would have skipped the file anyway: it never says "airflow".
  `create_dags` now takes the path to `system.yaml`, a `SystemConfig` or a dict, and the example
  is the file the DagBag test loads.

### Added

- **A BigQuery `AuditEventPublisher` for Python, and the audit contract suite for Python** (#257).
  - **`data_pipeline_gcp_bigquery.BigQueryAuditEventPublisher(client, project_id,
    dataset="job_control", table="audit_events")`** writes each `AuditEvent` as one row of
    `job_control.audit_events`, the ten columns of CONTRACT.md §4. It uses one parameterised
    `INSERT`, waited on, as the Java publisher does, and `flush()` has nothing to do. It is
    registered in the `audit` slot, so `discover().audit` finds it; like `BigQueryFinOpsSink`, it
    needs constructor arguments, so `RuntimeContextImpl.from_auto_config()` skips it with a
    WARNING and a deployment builds it.
  - **A failed write is never silent.** A run-level event (`RUN_START`, `RUN_END`,
    `RECONCILIATION`, `ERROR_RAISED`, `RETRY_ATTEMPTED`) raises, with the BigQuery error as its
    cause. An aggregate event logs at ERROR with the whole event and returns.
    `audit_failure_count` counts both. A payload JSON cannot encode (`NaN`, a circular
    reference) fails the same way.
  - **`data_pipeline_contract_tests.AuditEventPublisherContract`** mirrors the Java
    `AuditEventPublisherContractTest` (#209) test for test. The BigQuery publisher and an
    in-memory reference pass it, and a publisher that swallows a run-level failure fails it.
  - **Not yet:** as in Java, a failed aggregate is logged, not dead-lettered to a blob.

- **Entity schema files: an ODP's layout as configuration, not code.** One YAML (or JSON)
  file describes one entity: its name, its column headers in order, and one entry per field
  (`name`, `type`, `required`, and the `SchemaField` attributes `description`,
  `classification`, `masking` and `range`), plus HDR/TRL envelope overrides when they differ
  from the default.
  - **The loader is in `data-pipeline-core`:** `EntitySchemas.load(uri, store)` in Java,
    `data_pipeline_core.schema.load_entity_schema(uri, store)` in Python. The format, the rules
    and the messages are the same in both. A file is refused, naming the file and the entry,
    for an unknown key or type, a missing required entry, a duplicate field, header or key, a
    header that names no field, a field with no header, or an invalid classification, masking
    strategy or range.
  - **`data-pipeline-core` gains one dependency in each language:** SnakeYAML 2.3 (Java) and
    PyYAML (Python), so the `culvert` distribution now depends on PyYAML.
  - **The ODP loader (`original-data-to-bigqueryload-java`) takes `--schemaUri`** (a `gs://`
    URI or a local path). With it, any entity loads and `--entity` is only a label. Without it,
    the four built-in sample entities behave as before. Their layouts ship as schema files in
    `schemas/`, held equal to the built-in ones by a parity test.
    The launcher reads and checks the file before anything runs and ships its text with the
    stage, so a Dataflow worker never needs to reach a local path. A field named like one of
    the loader's audit columns (`_run_id`, `_extract_date`, `_processed_at`) is refused.

- **The Java `BlobStoreContractTest` checks `openInput` too** (#15), as the Python one does: the
  known object streams back its bytes, and a missing one fails when opened, as `get` does. The GCS
  and S3 contract fakes now stub their streaming reads. The Azure `BlobStore` is still a skeleton
  whose methods throw `UnsupportedOperationException`, so it has no contract subclass yet.
- **The rendered DAGs are loaded in Airflow's own `DagBag` in the tests** (#54): the documented DAG
  entrypoint, next to a `system.yaml`, parses with no import errors into every DAG `create_dags`
  builds. `ci.yml` gains an orchestration leg with Airflow 2.10.5, beside the one without it; it
  runs once the workflow is re-enabled (#14).
- **`GcsBlobStore` implements the whole `BlobStore` contract.** It lacked `open_input`,
  `open_output` and `copy`.
  - **`open_input` streams in ranged reads.** Before reading, one metadata request turns a missing
    object into `FileNotFoundError`. Every range is pinned to the object's generation, so an object
    replaced mid-read fails rather than mixing versions.
  - **`open_output`** is a resumable upload. It commits on close; an exception inside `with`
    cancels it.
  - **`copy`** is server-side. A missing source raises `FileNotFoundError`, and a non-GCS
    destination raises `NotImplementedError`.
  - **`open()`** still works, delegating to the two new methods. Its `"rb"` mode used to download
    the whole object; it now streams.
  - **The shared Python `BlobStoreContract`** now checks that a store implements every method and
    that `open_input` streams and fails on a missing object.
- **A GCP quickstart: GCS to BigQuery in 14 lines of Python** (#13), in `examples/python-quickstart/`.
  The starter is `pip install culvert[gcp]`: the one `culvert` distribution with an extra, rather
  than a separate starter package to version and publish. New pieces:
  - **`data_pipeline_core.run(source, transforms, sink)`** runs stages in this process. It is
    synchronous and streams records through in order. It retries nothing and swallows nothing.
    It returns the records read and written.
  - **`data_pipeline_core.BlobLinesSource`** reads JSON-lines or CSV objects from any `BlobStore`.
    It drops a byte-order mark, and refuses malformed lines and over-long CSV rows. It streams
    through a store's `open_input`.
  - **`data_pipeline_gcp_bigquery.BigQueryTableSink`** writes with BigQuery load jobs of up to
    10 000 records each. Each job is all or nothing and is waited on; a failure raises, leaving
    earlier batches loaded. A truncating write truncates once. Values JSON cannot carry (NaN,
    bytes, sets) are refused before their batch is sent.

  A test runs the example end to end with the GCS and BigQuery clients faked, and keeps it within
  20 lines.
- **Python stage policy decorators: `@masked`, `@quality_check` and `@governed`** (#3, Phase E).
  The governance and source contracts already referred to these decorators; they now exist, in
  `data_pipeline_core.decorators`. Each wraps a Transform's output, lazily, so they stack.
  - **`@masked`** masks fields with `governance_api.masker.mask`. A field's policy is the first
    that applies: an explicit `policy` for the named `fields`, then the schema field's `masking`,
    then `context.governance.masking_for(field, table)`. It returns new dicts and never changes
    its input.
  - **`@quality_check(schema, min_score, on_invalid=)`** validates each record with
    `DataQualityTransform`.
    - Valid records pass on.
    - Invalid ones go to `on_invalid`, or are dropped with a WARNING giving their count.
    - When the output ends with too few valid, it raises `QualityCheckFailed`. Its `failure_stage`
      is `VALIDATION`, for the code running the stage to record; nothing records it
      automatically yet.
  - **`@governed(table, classification, retention_days)`** declares the stage's table and
    governance (`governance_of(stage)`). Once the output is consumed, it reports them in one
    `context.lineage` event, with each field's classification and the policy's retention. It
    reports; it does not enforce.

  They are exported from `data_pipeline_core`, as the design imports them.

  **Where they differ from `docs/framework-evolution/02-redesign.md` §4:**
  - **`@quality_check`** has no `dimension`: it checks schema validity, the one check core has.
  - **`@governed`** needs the `table`, and takes a `DataClassification` value (`"restricted"`,
    not `"PII"`).
  - **`@masked`** takes `"partial"` where the design wrote `"last4"`. It masks the stage's
    output, as the design's prose says, not the input its example comment describes.

  Still open in #3: `bootstrap_runtime`, a starter, and the Java annotations.
- **Python `RuntimeContextImpl` rebuilds its registry after deserialization** (#122), as the Java
  `DefaultRuntimeContext` does.
  - **Before:** after a pickle round trip the registry was empty, and `get(Protocol)` raised
    `KeyError`.
  - **Now:** the first use rebuilds it from `AutoConfig.discover()`, once, under a lock.
  - **`RuntimeContextImpl.from_auto_config()`** is new, the twin of Java `fromAutoConfig`. It
    registers the first discovered class of each protocol that builds with no arguments. A class
    that needs arguments is skipped with a WARNING, as Java's `ServiceLoader` discovery skips a
    provider it cannot load.
  - **Driver-side `register()` entries** are still not shipped. `copy.copy()` and `deepcopy()`
    go through the same state, so a copy now rebuilds from discovery too; before, it came back
    empty.
  - **`register()` on an unpickled context** discovers first, then adds the entry, as Java does.
  - **One difference from Java:** Java resolves the six cross-cutting hooks with
    `AutoConfig.select()`. That honours `CULVERT_<CONTRACT>_PROVIDER`, drops unavailable
    providers, and refuses to choose between several. Python's AutoConfig has no selector, so
    the first buildable class is used, with a WARNING naming every candidate when there are
    several.
- **The proof harness runs on Cloud Composer** (#234; control-plane epic #188). This prepares the
  real-GCP run; the run itself is still to come.
  - **`--composer-env`:** scenarios 4 and 6 go through `gcloud composer environments run`, upload
    the DAG and its stores module, and wait until Composer has parsed the uploaded DAG.
  - **`--airflow-api`:** Airflow's state is read from its REST API, since Composer does not expose
    the metadata database.
  - **The DAG's stores** read Cloud SQL from the settings the Terraform gives Composer, with the
    password from Secret Manager.
  - **The Terraform** gains `proof_task_seconds`.
  - **The runbook** is `docs/CONTROL_PLANE_PROOF_GCP.md`, with an evidence template beside it.

  It was tested against a local Airflow 2.9.3 through a stand-in `gcloud`; not yet on GCP.
- **The Python `StageClaim`** (#196; control-plane epic #188). The claim on one stage of one unit
  for one period now has a Python mirror, method for method, of the Java port:
  - `data_pipeline_core.contracts.stage_claim.StageClaim`, with `try_claim` and `completion`;
  - the value types `StageKey`, `Claim`, `Acquired`, `Held` and `Completed`;
  - an AutoConfig `stage_claim` slot.

  `data-pipeline-postgres`, new on the Python side (`pip install culvert[postgres]`), implements
  it on the same tables and with the same statements as the Java `PostgresStageClaim`, so Java and
  Python claimants lock the same rows and so contend for the same stages. That follows from the
  identical SQL; no test yet runs a Java and a Python claimant against each other. `StageClaimContract` in
  `data-pipeline-contract-tests` mirrors the Java contract suite test for test. That includes the
  deterministic two-connection contention cases.

  `CompletionChecker` adapts a `StageClaim` to the
  `completion(unit=, stage=, period=)` call that a rendered DAG's stage gate makes.
- **Readiness as a gate predicate** (Java, #230; control-plane epic #188).
  A task can now wait for its inputs as well as for other stages:
  - `StageGate.READY` (`"culvert.gate.ready"`) = `true` in `TaskSpec.params`
    closes the gate until `InputReadiness.readiness(unit, period)` is ready.
    An undeclared unit is never ready. Any other value is refused at render
    time, naming the task. A task may carry both gate keys.
  - `StageGate.forReadiness(readiness)` and `new StageGate(stageClaim, readiness)`
    re-check it in a Java job; `Result.inputsNotReady()` names each input
    not ready. A gate kind with no store to read is refused, never let through.
  - `AirflowDagRenderer` and `ComposerDagRenderer` emit the check in the task
    callable, before any job-control call, through
    `StageGateConfig.readinessVariable(...)`. `StageGateConfig.builder()` makes
    a readiness-only config. `SubstrateDagRenderer` refuses a readiness-gated
    task, as it does a stage-gated one.
  - DAGs without a readiness gate render exactly as before.
  - Culvert ships no Python `InputReadiness`: the deployment supplies the
    object `readinessVariable` names.

## [0.4.0] — 2026-10-03

The W2 batch: the control plane (epic #188), Phases 1 and 2 except the Python
StageClaim (#196). Every
change is in the Java libraries. The Python packages carry no change and are
released at the same version, so Java and Python stay on one version.
Two libraries are new on Maven Central: `data-pipeline-postgres` and
`data-pipeline-console`.

### Added

- **`InputReadiness`: whether every input a unit expects is ready for a
  period** (Java, #198; control-plane epic #188). It is a port and an
  adapter; no gate consumes it yet.
  - **The port:** a new optional port in core:
    - `declareExpected(unit, inputs)` sets a unit's default;
    - `declareExpected(unit, period, inputs)` sets one period's own;
    - `publish(InputAttempt)` appends an attempt;
    - `readiness(unit, period)` answers.
    `Readiness` names each input that is missing, failed or pending, and
    `isReady()` is the expected set minus the ready-and-validated set: an
    anti-join, not a count.
  - **The rule** is `ReadinessResolver`, shared by every backend:
    - within an attempt, the earliest terminal event wins;
    - a failed attempt is superseded only by a retry that names it (`retryOf`,
      as CONTRACT.md §7's `previous_run_id`) and is recorded after it, so a
      later success that does not name it leaves the input failed, and retry
      links cannot form a cycle;
    - an undeclared unit is never ready.
  - **`PostgresReadiness`:** two new tables in `job_control.sql`, the
    catalogue and an insert-only ledger. A readiness read is one statement.
  - **Tests:** `InputReadinessContractTest` (17) passes on an in-memory
    reference and on PostgreSQL.

- **`max_concurrency` on a fan-out** (Java, #199; control-plane epic #188).
  - **The dial:** an optional `DagSpec.maxConcurrency()` moves a multi-unit
    fan-out from one task at a time (`1`) to `N` at once.
  - **Airflow and Composer:** render it as the DAG's `max_active_tasks`.
  - **`SubstrateDagRenderer`:** also pins `deferrable=False` on its pod and
    Cloud Run operators, because Airflow does not count deferred tasks against
    the cap.
  - **Validation:** a value below 1 is rejected at render time, naming the
    DAG. Without the property, output is byte-identical to before.

- **Gate predicates: a task re-checks the control store before it runs**
  (Java, #197; control-plane epic #188).
  - **The shape:** `TaskSpec.params` key `culvert.gate.completed`, a `List`
    of stages that must be completed for the task's unit and period.
  - **Render-time validation:** every renderer refuses a malformed gate,
    naming the task, including any other key starting with `culvert.gate`.
    A DAG with no gate renders byte-identically to before (pinned by golden
    files).
  - **The re-check:** `StageGate` for Java runners.
    `AirflowDagRenderer.withStageGate(...)`, and `ComposerDagRenderer`
    through it, emit the check at the top of the gated task's callable, which
    fails the task while the gate is closed. `SubstrateDagRenderer` refuses
    gated tasks: it cannot re-check a pod or Cloud Run job before it starts.
  - **`StageClaim.completion(key)`:** a read of a stage's completion that
    never claims or waits, added to the port for the re-check, with three
    contract tests. It is a new abstract method: a `StageClaim`
    implementation outside Culvert must add it.
- **`StageClaim`: a stage cannot double-start** (Java, #195; control-plane epic
  #188).
  - **The port:** a new optional port in core,
    `tryClaim(StageKey(unit, stage, period), claimant, maxWait)`, returns one
    of three results:
    - `Acquired`: the caller holds the stage and must `complete()` or
      `close()` it;
    - `Held`: another claimant holds it;
    - `Completed`: the stage is done, and it never runs again.
  - **Discovery:** `AutoConfig.stageClaim()` is empty on backends that cannot
    lock (BigQuery, Athena, DynamoDB).
  - **`PostgresStageClaim`:** the claim is a row lock held by an open READ
    COMMITTED transaction. A claimant that dies releases its claim when the
    server ends its session, and the next claimant runs the stage. There is
    no lease, by design (see its javadoc). Two new insert-only tables in
    `job_control.sql` back it.
  - **Tests:** `StageClaimContractTest` drives two claimants in a fixed order
    rather than racing threads. It passes on an in-memory reference and on
    PostgreSQL.
  - **Not yet:** the Python mirror is #196.
- **`PostgresContainer` in `data-pipeline-it-support`** (Java, #194). A
  Testcontainers PostgreSQL 16 fixture. Each `newConnection()` and each
  `getConnection()` of its unpooled `newDataSource()` is a separate server
  session, so integration tests can contend for a lock between two
  connections, as the coming `StageClaim` port (#195) needs.
- **`data-pipeline-postgres`: job control on PostgreSQL** (Java, #193;
  control-plane epic #188, Phase 2). `PostgresJobControlRepository` is a
  plain-JDBC `JobControlRepository`. It runs the same on Cloud SQL, RDS or a
  self-hosted server.
  - It passes the shared `JobControlRepositoryContractTest` unchanged, on a
    real PostgreSQL 16 server started from embedded binaries (no Docker).
  - Like every backend, the ledger is append-only, and reads rank a run's
    rows so that the earliest terminal state wins.
  - A duplicate `createJob` is rejected by the server through a partial unique
    index.
  - Each transition locks the run's opening row, so writers racing the same
    transition are serialised. The other backends cannot do that.
  - The DDL ships with the module as `job_control.sql`. It is plain SQL; no
    migration tool is chosen.
  - `AutoConfig` discovers it when `CULVERT_POSTGRES_URL` is set.
- **`data-pipeline-console`** (Java, #190; control-plane epic #188, Phase 1).
  `ConsoleReadService` gives read-only operator views over
  `JobControlRepository`: a run, the pending runs, the entity status board,
  the failures, and an FDP model's status for a system and extract date. It
  takes the repository `AutoConfig` discovers and binds to no cloud SDK. It
  calls only the five read methods: never a write, and never
  `cleanupPartialLoad`, which deletes data. A failed run stays failed in every
  view, and its summary says a retry runs under a new run id.
- **The `culvert` command line** (Java, #191). Run as `CulvertCli`, it has five
  read-only commands:
  - `runs` lists active runs only, and says so.
  - `run <runId>` shows one run.
  - `entities` and `failures` take `--system` and `--date`.
  - `adapters` lists every contract with its bound adapters or "(unbound)". It
    also lists the providers `AutoConfig` failed to load, which `AutoConfig`
    otherwise skips silently, and exits 1 if there are any.

  Before reading, the list commands warn that they read the whole job-control
  table. There is no watch mode, and no installed launcher yet: the module
  README shows how to run it.
- **The console module cannot depend on a cloud** (#192). A Maven Enforcer
  `bannedDependencies` rule fails the build if a Google Cloud, AWS or Azure
  SDK (including Google auth and gRPC), or a Culvert GCP, AWS or Azure adapter
  module, reaches its classpath, directly or transitively.

## [0.3.0] — 2026-10-02

The W1 batch (Release board #204): one version again across Java and Python.

### Added

- **`BigQueryWarehouse.merge()` works** (Java and Python, #206). It upserts
  the source into the target with one GoogleSQL `MERGE`, taking the column
  list from the target table's schema: non-key columns are updated, and all
  columns are inserted. It returns the DML affected-row count. A key that is
  not a target column is refused, naming it, before anything runs. It used to
  throw `UnsupportedOperationException` / `NotImplementedError`. The Warehouse
  contract tests now cover `merge` in both languages. A backend declares
  `merge` unsupported explicitly, and must then throw: `AthenaWarehouse` does
  (no MERGE outside Iceberg tables).
- **Lineage, FinOps and audit contract tests** (Java, #209).
  `LineageEmitterContractTest` and `FinOpsSinkContractTest` check that a
  complete or a minimal event or record is accepted, and that each one
  reaches the backend once wherever the binding can observe it.
  `AuditEventPublisherContractTest` checks every event kind through publish
  and flush, flush on an empty buffer, and publish after flush. It also holds
  the publisher to its no-silent-failure rule: losing a run-level event fails
  the run, and losing an aggregate event does not. The framework's no-op
  lineage and FinOps defaults pass, so doing nothing stays legal. So do
  `DataCatalogLineageEmitter` (deprecated), `BigQueryFinOpsSink` and
  `BigQueryAuditEventPublisher`. AWS adapters for these await the backend
  ruling.
- **Shared observability contract tests** (Java, #208).
  `ObservabilityHookContractTest` checks that counters, gauges and
  histograms reach the backend with their name, value and tags; that `null`
  tags mean none; that log levels are case-insensitive; and that a span ends
  once, with its attributes, however often it is closed.
  `StageMetricsHookContractTest` mirrors the Python `StageMetricsHookContract`
  case for case, including its core guarantee that a monitoring-backend
  failure never reaches the pipeline. `CloudTraceObservabilityHook`,
  `CloudMonitoringMetricsHook`, `CloudWatchObservabilityHook` and
  `CloudWatchStageMetricsHook` pass them.
- **Python `BlobStore.head(uri) -> BlobMetadata`** (#201), matching Java's
  (#200) field for field: size, the ETag version token, last-modified and
  custom metadata, read without the object's bytes. `GcsBlobStore` makes one
  metadata GET (`Bucket.get_blob`). A missing object raises
  `FileNotFoundError`, as `get` does. A missing ETag becomes `""`, and a
  removed custom-metadata key is dropped. `BlobStoreContract` covers both
  cases.
- **Shared `Source` and `Sink` contract tests** (Java, #207).
  `SourceContractTest` and `SinkContractTest` check what the interfaces
  promise, for every adapter:
  - a read never returns `null` and yields each record the backend holds;
  - a write hands records to the backend in iterator order;
  - a `null` record, a rejected write, and a closed source or sink all fail
    loudly rather than losing data quietly.
  `PubSubSource`/`PubSubSink` and `SqsSource`/`SqsSink` pass them. Whether
  a sink's order guarantee also covers delivery order is still open (#207).

## [0.2.0] — 2026-09-17

Published to Maven Central only (`com.enrichmeai.culvert:*` 0.2.0, built from
#200). The Python packages were not published at 0.2.0: PyPI `culvert` goes
from 0.1.1 to 0.3.0, which carries the Python side of this section too.

### Breaking

- **`Warehouse.loadFromUri` now takes a required `LoadOptions`** (Java and
  Python). Before this, the method had no way to express what should happen to
  data already in the target, so each backend chose — and BigQuery applied its
  own default of `WRITE_APPEND`, which meant **re-running the same extract
  silently doubled the data**. There is deliberately no three-argument
  overload: a defaulted disposition is precisely what caused the bug. Pass
  `LoadOptions.append()` to keep the 0.1.x behaviour exactly. Full upgrade
  instructions in [MIGRATION.md](MIGRATION.md).
- Backends that cannot honour a requested disposition must now **throw, naming
  it**, rather than silently downgrading to append. `AthenaWarehouse` refuses
  anything but `APPEND` (no DML on non-Iceberg tables).

### Fixed

- **Nothing writes `job_control.*` outside the port any more.** `fdp-trigger`
  built its own parameterised `INSERT`, and `postgres-cdc-streaming` carried a
  second, unregistered `JobControlRepository` implementation — the shadow model
  the architecture forbids. Both now call the library adapter; the CDC copy is
  deleted.
- **The orchestration job-control reader no longer lets recency bury a
  failure.** `BigQueryJobControl.get_entity_status` collapsed several rows per
  entity with `ROW_NUMBER() … ORDER BY updated_at DESC`, so a later row could
  hide a recorded failure and the dependency checker would let downstream
  FDP/CDP transforms fire over an entity whose load had failed. Collapse is now
  by terminal-state precedence: `failed` outranks everything, `succeeded`
  outranks every non-terminal status, and recency only breaks ties among
  undecided rows. **Consequence:** a retry that succeeds does not clear a failed
  entity — per the contract a retry takes a new `run_id` and the failed run
  stays failed.
- **A reconciliation mismatch can no longer end `SUCCEEDED`.** The ingestion
  runner recorded the mismatch with `markFailed` and then returned normally, so
  the caller went on to `updateStatus(SUCCEEDED)` — an `UPDATE … SET status`
  that overwrote the failure it had just written. A load that did not reconcile
  reported green in the one table an operator would check. Reconciliation now
  runs **before** the target is written, and both it and the post-load
  integrity check are terminal.
- **Re-running an extract leaves one copy of the data, not two** — the load
  deletes the extract date's prior rows before appending.
- **The segment-transform job now reports completion**, so `fdp-trigger`'s
  dedup gate stops blocking every re-run. Nothing had ever written a terminal
  status, so a row stayed `running` forever and suppressed all later runs,
  including retries after a failure.
- **The Maven publish gate hardcoded `0.1.0`** and would have failed every
  future release at its first step.
- The whole-repo build works on JDK 25 as well as 21.

### Added

- **`BlobStore.head(uri)` → `BlobMetadata`** (Java; #200) — size, the store's
  version token (ETag), last-modified and custom metadata, without reading the
  object. For loaders that must be idempotent by object version: a loader
  keyed on `(uri, etag)` skips what it has loaded and loads a republished
  object as new. Implemented for GCS and S3; the Azure skeleton throws like its
  other methods; `BlobStoreContractTest`, `BlobStoreFixtures` and every
  in-memory double carry it. **Breaking for third-party `BlobStore`
  implementations**, which must add the method. Python parity is its own issue.
- **`NoOpJobControlRepository`** (Java; #200) — for a deployment whose run
  state is written by an external orchestrator from a run summary the
  component emits. Explicitly registered, never auto-discovered and never a
  fallback: choosing it is a decision a deployment states in its own code.
  Reads answer empty; writes record nothing.
- **`BigQueryJobControlRepository` (Python)** — the BigQuery adapter for the
  write path of the `JobControlRepository` port (`create_job`, `update_status`,
  `mark_failed`), registered under the `job_control` entry-point slot. The
  Python side previously had *no* implementation of that port, which is why two
  deployments hand-rolled their own `job_control` SQL. Reads stay in
  `data_pipeline_orchestration._job_control` until `pipeline_jobs` becomes a
  projection.
- `MIGRATION.md` — breaking changes and how to upgrade.
- Root aggregator POM: one command builds the libraries and every deployment,
  with a CI guard that no deployment pins a library version other than the
  reactor's.
- `ExecutionSubstrate` / `SubstrateDagRenderer`: the orchestration substrate
  (Composer 2 + GKE pods, Composer 3, or Cloud Run jobs) is selected by
  configuration rather than hardcoded.

### Changed

- **Relicensed from MIT to Apache License 2.0** (2026-08-20). Rationale: an
  explicit patent grant from every contributor (and patent-retaliation
  termination) that enterprise dependency review expects of infrastructure
  code; built-in contribution licensing (§5); an explicit trademark
  reservation (§6); and one license posture across EnrichMeAI projects
  (Cistern is Apache-2.0). All code to date is the copyright of Good Shepherd
  Software Consultancy Limited, so no contributor consent was required.
  Versions already published under MIT (PyPI `culvert` 0.1.0, Maven Central
  `com.enrichmeai.culvert:*` 0.1.0) remain MIT — that grant is irrevocable;
  Java 0.2.0 was the first release to ship Apache-2.0 metadata, and Python
  0.3.0 is the first on PyPI. Added the canonical `LICENSE` text and a
  `NOTICE` file; updated license metadata in every `pyproject.toml`, the
  parent POM, and docs.

## [0.1.0] — 2026-07-15

**RELEASED — both ecosystems. Python: `culvert` 0.1.0 on PyPI (2026-07-11). Java:
`com.enrichmeai.culvert:*` 0.1.0 on Maven Central, 19 artifacts (2026-07-15).**

Culvert's first public release. Every contract interface in the core has at
least one concrete adapter; the Python distribution `culvert` (one wheel with
`[gcp]`/`[orchestration]`/`[transform]`/`[all]` extras, all nine GCP adapters
auto-discoverable) is **live on PyPI** — published only after the reference
deployments ran end-to-end on a real GCP project (Cloud Run + BigQuery +
Pub/Sub, event-driven), which caught eight production-only bugs that every
local/emulator test had passed. The Java reactor is at the same feature bar,
frozen at tag `java-0.1.0` and verified Maven-Central-ready (all 18 modules
carry sources+javadoc; POM metadata complete); its publish to
`com.enrichmeai.culvert:*` is the remaining half of the coordinated release.
See `docs/framework-evolution/13-python-parity-release.md` and `RELEASE.md`.
(The predecessor framework's `1.0.x` line is unrelated and retired; Culvert
versions start fresh at 0.1.0.)

### Java libraries (`com.enrichmeai.culvert:*`) — Sprint 9–16 additions

- **Sprint 9 (exec core)** — `data-pipeline-core-java`: `DefaultRuntimeContext` wiring through `JobControlRepository`; `governance` package (`PiiMaskingGovernancePolicy`, `MaskingPolicy`, `RetentionPolicy`); `lineage` support types; `finops` package (`BudgetGovernancePolicy`, `CostMetrics`, `FinOpsTag`). `RuntimeContext` and `GovernancePolicy` contracts fully covered.
- **Sprint 10 (emulator ITs)** — `data-pipeline-it-support-java`: Testcontainers GCP emulator fixtures (`BigQueryEmulatorContainer`, `FakeGcsServerContainer`); `*IT.java` tests activated by `mvn -P it verify`. All adapter modules gained corresponding IT tests.
- **Sprint 11 (orchestration)** — `data-pipeline-orchestration-java`: cloud-neutral DAG model (`DagSpec`, `TaskSpec`); `PipelineToDagSpec` translator; `AirflowDagRenderer` + `ComposerDagRenderer` (both implement `DagRenderer`). Scheduler-agnostic; no Airflow runtime dependency. 61 tests.
- **Sprint 12 (observability)** — `data-pipeline-gcp-observability-java`: `CloudTraceObservabilityHook` (`ObservabilityHook`); `DataCatalogLineageEmitter` (`LineageEmitter`); `CloudMonitoringMetricsHook`; `CulvertMdcPopulator` for structured-log correlation. 20 tests.
- **Sprint 13 (FinOps)** — `data-pipeline-gcp-bigquery-java` `BigQueryFinOpsSink` (`FinOpsSink` impl) + `BigQueryCostTracker`; `data-pipeline-gcp-gcs-java` `GcsCostTracker`; `data-pipeline-gcp-pubsub-java` `PubSubCostTracker`. `FinOpsSink` contract fully implemented.
- **Sprint 14 (data quality)** — `data-pipeline-core-java` `dataquality` package: `DataQualityTransform`, `ValidationResult`, `FieldViolation`, `ViolationKind`, `NumericRange`; `data-pipeline-gcp-gcs-java` `QuarantineHandler` + `FailedRowRecord` for quarantine-path routing.
- **Sprint 15 (CI gate)** — `.github/workflows/ci.yml`: per-module parallel matrix (Java 21); integration-test stage (`-P it verify`); PR check suite blocking merge until all contract modules pass.
- **Sprint 16 (hardening)** — Dataflow perf/load-test notes (`docs/PERF_TUNING.md`); security review (`docs/SECURITY_IAM.md`, `docs/SECURITY_CVE.md`); operational runbook (`docs/RUNBOOK.md`); SLO/alerting docs (`docs/SLO_ALERTING.md`); release dry-run (T16.4, this ticket).

### Contract completion status at 0.1.0

| Contract | Adapter(s) |
|---|---|
| `Source` | `PubSubSource` |
| `Sink` | `PubSubSink` |
| `Transform` | `DataQualityTransform` (core) |
| `Pipeline` | `DataflowPipeline` |
| `PipelineStage` | core framework |
| `RuntimeContext` | `DefaultRuntimeContext` |
| `JobControlRepository` | `BigQueryJobControlRepository` |
| `BlobStore` | `GcsBlobStore`, `S3BlobStore`, `AzureBlobStore` |
| `Warehouse` | `BigQueryWarehouse` |
| `AuditEventPublisher` | `BigQueryAuditEventPublisher` |
| `GovernancePolicy` | `PiiMaskingGovernancePolicy`, `BudgetGovernancePolicy` |
| `LineageEmitter` | `DataCatalogLineageEmitter` |
| `ObservabilityHook` | `CloudTraceObservabilityHook` |
| `StageMetricsHook` | `CloudMonitoringMetricsHook` |
| `FinOpsSink` | `BigQueryFinOpsSink` |
| `SecretProvider` | `SecretManagerProvider` |

**Java reactor at 0.1.0: 13 modules, 478 tests (0 failures, 0 errors).**

### Not published in this release

- Maven Central publication is a manual gate; see [RELEASE.md](RELEASE.md) for the procedure.
- This release entry documents the dry-run only — no artifact was uploaded.
- **Signing — mechanism verified, passphrase is the only missing input.** GPG key `11921786` (rsa4096, Joseph Aruja) is in the keyring and **can sign headlessly** — confirmed by a direct `gpg --batch --pinentry-mode loopback --detach-sign` which produced a valid `.asc`. The key is **passphrase-protected**, so the `maven-gpg-plugin` `release` dry-run needs `-Dgpg.passphrase=<key passphrase>` (Joseph's secret — intentionally not supplied here). The artifact-assembly dry-run was therefore completed with `-Dgpg.skip=true` (BUILD SUCCESS, all 13 jar trios assembled); the signing step is proven-working pending the passphrase at real-release time. To sign in CI/non-interactive: `allow-loopback-pinentry` in `~/.gnupg/gpg-agent.conf` + `-Dgpg.passphrase=$KEY_PASSPHRASE`.

---

### 0.1.0 foundation — the first feature-complete dev-cycle (Sprints 0–8)

The earlier foundation of the same unreleased 0.1.0 (the Sprint 9–16 additions above build on this). **Not yet published to PyPI / Maven Central** — that step waits for explicit go.

### Java libraries (`com.enrichmeai.culvert:*`)

- `data-pipeline-core` — cloud-neutral kernel: 16 contract interfaces (Source, Sink, Transform, Pipeline, PipelineStage, RuntimeContext, JobControlRepository, BlobStore, Warehouse, AuditEventPublisher, GovernancePolicy, LineageEmitter, ObservabilityHook, StageMetricsHook, FinOpsSink, SecretProvider) + supporting records (incl. `StageMetrics`) + `AutoConfig` ServiceLoader-driven registry. 36 tests.
- `data-pipeline-gcp-secrets` — SecretManagerProvider implementing SecretProvider. 4 tests.
- `data-pipeline-gcp-bigquery` — three impls under one module: BigQueryWarehouse (Warehouse, 12), BigQueryJobControlRepository (JobControlRepository, 17), BigQueryFinOpsSink (FinOpsSink, 11). 40 tests.
- `data-pipeline-gcp-gcs` — GcsBlobStore (BlobStore). 17 tests.
- `data-pipeline-gcp-pubsub` — PubSubSource + PubSubSink (Source + Sink). 17 tests.
- `data-pipeline-gcp-observability` — CloudTraceObservabilityHook + DataCatalogLineageEmitter. 20 tests.
- `data-pipeline-gcp-dataflow` — DataflowPipeline (Pipeline) + Beam-bridging utility methods. 12 tests.
- `data-pipeline-tester` — Mockito-helper fixture builders for 5 protocols. 15 tests.
- `data-pipeline-contract-tests` — abstract JUnit contract test classes (SecretProvider, BlobStore, Warehouse). 1 smoke test.

**Java reactor: ~172 tests across 9 modules.**

### Python libraries (`data-pipeline-*`)

- `data-pipeline-core` — Python Protocols mirroring the Java contracts; `AutoConfig` registry + decorator surface (`@pipeline`, `@stage`, `@source`, `@sink`, `@transform`). 11 tests.
- `data-pipeline-gcp-bigquery` — BigQueryWarehouse Python equivalent. 10 tests.
- `data-pipeline-gcp-gcs` — GcsBlobStore Python equivalent. 12 tests.
- `data-pipeline-gcp-pubsub` — PubSubSource + PubSubSink Python equivalents. 10 tests.
- `data-pipeline-contract-tests` — pytest mixin classes mirroring the Java abstract contract test classes. 2 smoke tests.

Plus the Stage 1 deprecation shims (`gcp-pipeline-tester`, `gcp-pipeline-transform`, `gcp-pipeline-framework`, `gcp-pipeline-orchestration`) that re-export from the renamed `data-pipeline-*` packages.

### Tooling and process

- `docs/framework-evolution/03-dev-process.md` — orchestrator / advisor / dev-agent role model, sprint-branch workflow, oversized-ticket split rule, standup-comment protocol, 5-minute retro.
- `docs/framework-evolution/04-sprint-plan.md` — 8-sprint plan.
- `uat/` — WireMock 3.5.4 harness with `docker-compose.uat.yml` + 3 sample HTTP-style mock endpoints. Internal-demo only.

## Sprint history

| Sprint | Closed | Tickets | Tests added |
|---|---|---|---|
| 0 | 2026-05-26 | Plan backlog 8 sprints deep, scaffold sprint-1 modules | — |
| 1 | 2026-05-26 | #5 secrets / #6 bigquery-warehouse / #7 gcs / #8 bq-job-control / #9 bq-finops | 66 |
| 2 | 2026-05-27 | #23 pubsub / #24 observability / #25 dataflow / #26 tester | 64 |
| 3 | 2026-05-27 | Python GCP modules (bigquery + gcs + pubsub) | 32 |
| 4 | 2026-05-27 | AutoConfig + decorators (Java + Python) | 14 |
| 5 | 2026-05-27 | Contract test scaffolding (Java + Python) | ~15 |
| 6 | 2026-05-27 | WireMock UAT harness | — |
| 7 | 2026-05-27 | Release prep docs (this changelog + RELEASE.md) | — |
| 8 | 2026-05-27 | AWS / Azure skeletons + book v2 outline (planned) | TBD |

## Not yet shipped

- Publishing to PyPI / Maven Central — see [RELEASE.md](RELEASE.md) for the procedure when ready.
- Repo rename — completed (`enrichmeai/culvert`); the procedure doc has been retired.
- Book v1 ship to Leanpub / other channel — separate workflow, not in scope for this changelog.
