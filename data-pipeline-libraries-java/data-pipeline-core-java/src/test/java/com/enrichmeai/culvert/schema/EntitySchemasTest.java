package com.enrichmeai.culvert.schema;

import com.enrichmeai.culvert.contracts.BlobMetadata;
import com.enrichmeai.culvert.contracts.BlobStore;
import com.enrichmeai.culvert.dataquality.DataQualityTransform;
import com.enrichmeai.culvert.dataquality.FieldViolation;
import com.enrichmeai.culvert.dataquality.NumericRange;
import com.enrichmeai.culvert.dataquality.ValidationResult;
import com.enrichmeai.culvert.dataquality.ViolationKind;
import com.enrichmeai.culvert.governance.DataClassification;
import com.enrichmeai.culvert.governance.MaskingPolicy;
import com.enrichmeai.culvert.governance.MaskingStrategy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.FileNotFoundException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link EntitySchemas}: the format, and every way a file is refused. The Python
 * {@code test_schema_files.py} runs the same cases and expects the same messages.
 */
class EntitySchemasTest {

    private static final String FULL = """
            entity: customers
            version: 2
            description: Customer records
            headers: [customer_id, ssn, age, score]
            fields:
              - name: customer_id
                type: string
                required: true
              - name: ssn
                type: STRING
                required: true
                description: Social security number
                classification: restricted
                masking: {strategy: partial, replacement: "#"}
              - name: age
                type: INT64
                range: {min: 0, max: 150}
              - name: score
                type: FLOAT64
                classification: INTERNAL
                masking: hash
            primary_key: [customer_id]
            partition_key: age
            envelope:
              system_id: Retail
              csv_header_row: false
            """;

    @Test
    void readsEveryPartOfTheFormat() {
        EntitySchemaFile file = EntitySchemas.parse(FULL, "customers.schema.yaml");

        assertThat(file.headers()).containsExactly("customer_id", "ssn", "age", "score");
        assertThat(file.envelope()).isEqualTo(new EnvelopeSettings(Optional.of("Retail"), Optional.of(false)));
        assertThat(file.schema()).isEqualTo(new EntitySchema("customers", List.of(
                SchemaField.required("customer_id", "STRING"),
                new SchemaField("ssn", "STRING", "REQUIRED", Optional.of("Social security number"),
                        Optional.of(DataClassification.RESTRICTED),
                        Optional.of(new MaskingPolicy(MaskingStrategy.PARTIAL, "#", ""))),
                SchemaField.nullable("age", "INT64").withRange(NumericRange.of(0, 150)),
                new SchemaField("score", "FLOAT64", "NULLABLE", Optional.empty(),
                        Optional.of(DataClassification.INTERNAL), Optional.of(MaskingPolicy.of(MaskingStrategy.HASH)))),
                "2", Optional.of("Customer records"), List.of("customer_id"), Optional.of("age")));
    }

    @Test
    void readsJsonToo() {
        String json = """
                {"entity": "accounts", "headers": ["account_id", "balance"],
                 "fields": [{"name": "account_id", "type": "STRING", "required": true},
                            {"name": "balance", "type": "NUMERIC"}]}
                """;

        EntitySchemaFile file = EntitySchemas.parse(json, "accounts.schema.json");

        assertThat(file.schema()).isEqualTo(EntitySchema.of("accounts", List.of(
                SchemaField.required("account_id", "STRING"), SchemaField.nullable("balance", "NUMERIC"))));
        assertThat(file.envelope()).isEqualTo(EnvelopeSettings.defaults());
    }

    @Test
    void loadsALocalPathAndAFileUri(@TempDir Path dir) throws Exception {
        Path path = dir.resolve("accounts.schema.yaml");
        Files.writeString(path, "entity: accounts\nheaders: [id]\nfields: [{name: id, type: STRING}]\n");

        assertThat(EntitySchemas.load(path).schema().name()).isEqualTo("accounts");
        assertThat(EntitySchemas.load(path.toString(), null).headers()).containsExactly("id");
        assertThat(EntitySchemas.load(path.toUri().toString(), null).headers()).containsExactly("id");
    }

    @Test
    void loadsARemoteUriThroughTheStore() {
        BlobStore store = new OneObjectStore("gs://schemas/accounts.schema.yaml",
                "entity: accounts\nheaders: [id]\nfields: [{name: id, type: STRING}]\n");

        assertThat(EntitySchemas.load("gs://schemas/accounts.schema.yaml", store).schema().name())
                .isEqualTo("accounts");
        assertThatThrownBy(() -> EntitySchemas.load("gs://schemas/missing.schema.yaml", store))
                .isInstanceOf(SchemaFileException.class)
                .hasMessageStartingWith("gs://schemas/missing.schema.yaml: cannot read the schema file");
        assertThatThrownBy(() -> EntitySchemas.load("gs://schemas/accounts.schema.yaml", null))
                .isInstanceOf(SchemaFileException.class)
                .hasMessageContaining("no store to read a remote schema file from");
    }

    @Test
    void readsAllowedValues() {
        EntitySchemaFile file = EntitySchemas.parse(
                "entity: accounts\nheaders: [status]\nfields: [{name: status, type: STRING, allowed: [A, I, C]}]",
                "accounts.schema.yaml");

        assertThat(file.schema().fields())
                .containsExactly(SchemaField.nullable("status", "STRING").withAllowed(List.of("A", "I", "C")));
    }

    private static final String NOT_A_STRING =
            "must be a non-blank string (quote it if YAML reads it as another type, e.g. 'on' or 'no')";
    private static final String BLANK = "must be a non-blank string";

    /**
     * Blank and repeated allowed values (#293), the same table as Python's {@code ALLOWED_MATRIX}: the
     * list as the document writes it, then the values read, or the refused index and its whole message.
     * The escapes reach the parser as escapes: both YAML readers fold a raw U+0085 as a line break.
     */
    static Stream<Arguments> allowedMatrix() {
        return Stream.of(
                accepted("[\"A\", \"I\", \"C\"]", "A", "I", "C"),
                refused("[\"A\", \"I\", \"A\"]", 2, "duplicate value 'A'"),
                refused("[\"\"]", 0, NOT_A_STRING),
                refused("[\" \"]", 0, NOT_A_STRING),
                accepted("[\"\\u0085\"]", "\u0085"),
                refused("[\"\\u00a0\"]", 0, BLANK),
                refused("[\"\\u202f\"]", 0, BLANK),
                accepted("[\"A\\u0085\"]", "A\u0085"),
                refused("[\"\\u2007\"]", 0, BLANK),
                accepted("[\"A\", \"\\u0085\"]", "A", "\u0085"),
                accepted("[\" \\u0085 \"]", " \u0085 "),
                refused("[\"\\u0085\", \"\\u0085\"]", 1, "duplicate value '\u0085'"),
                refused("[\"\\u00a0 \"]", 0, BLANK),
                refused("[\"\\u00a0\", \"\\u00a0\"]", 0, BLANK),
                refused("[\"A\", \"A\", \"\\u00a0\"]", 1, "duplicate value 'A'"),
                refused("[\"\\u00a0\", 1]", 1, NOT_A_STRING),
                refused("[\"\\u00a0\", \" \"]", 1, NOT_A_STRING),
                refused("[\"A\", 1]", 1, NOT_A_STRING),
                refused("[\"\\u00a0\", \"A\", \"A\"]", 0, BLANK),
                refused("[\"A\", \"A\", \" \"]", 2, NOT_A_STRING));
    }

    private static Arguments accepted(String allowed, String... values) {
        return Arguments.of(allowed, List.of(values), null);
    }

    private static Arguments refused(String allowed, int index, String message) {
        return Arguments.of(allowed, null, "fields[0].allowed[" + index + "]: " + message);
    }

    /** One STRING field with these allowed values. */
    private static String document(String format, String allowed) {
        return format.equals("json")
                ? "{\"entity\": \"accounts\", \"headers\": [\"status\"], \"fields\":"
                        + " [{\"name\": \"status\", \"type\": \"STRING\", \"allowed\": " + allowed + "}]}"
                : "entity: accounts\nheaders: [status]\n"
                        + "fields:\n  - name: status\n    type: STRING\n    allowed: " + allowed + "\n";
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("allowedMatrix")
    void allowedMatrix(String allowed, List<String> values, String message) {
        for (String format : List.of("yaml", "json")) {
            String text = document(format, allowed);
            if (values != null) {
                assertThat(EntitySchemas.parse(text, "s." + format).schema().fields())
                        .containsExactly(SchemaField.nullable("status", "STRING").withAllowed(values));
            } else {
                assertThatThrownBy(() -> EntitySchemas.parse(text, "s." + format))
                        .isInstanceOf(SchemaFileException.class)
                        .hasMessage("s." + format + ": " + message);
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("allowedMatrix")
    void allowedMatrixDocumentsHoldNoRawNextLine(String allowed) {
        assertThat(document("yaml", allowed) + document("json", allowed)).doesNotContain("\u0085");
    }

    @ParameterizedTest
    @ValueSource(strings = {"yaml", "json"})
    void listedNextLineReachesTheRowCheck(String format) {
        assertThat(validateNextLine(format, "[\"A\", \"\\u0085\"]").isValid()).isTrue();

        ValidationResult<Map<String, Object>> unlisted = validateNextLine(format, "[\"A\"]");
        assertThat(unlisted).isInstanceOf(ValidationResult.InvalidRow.class);
        assertThat(((ValidationResult.InvalidRow<Map<String, Object>>) unlisted).violations())
                .extracting(FieldViolation::violationKind).containsExactly(ViolationKind.NOT_ALLOWED);
    }

    private static ValidationResult<Map<String, Object>> validateNextLine(String format, String allowed) {
        EntitySchema schema = EntitySchemas.parse(document(format, allowed), "s." + format).schema();
        return new DataQualityTransform<Map<String, Object>>(schema, Function.identity())
                .validate(Map.of("status", "\u0085"));
    }

    @Test
    void directAllowedBlankRuleIsUnchanged() {
        SchemaField field = SchemaField.nullable("s", "STRING");

        assertThat(field.withAllowed(List.of("\u0085")).allowed()).contains(List.of("\u0085"));
        for (String blank : List.of("\u00a0", "\u2007", "\u202f")) {
            assertThatThrownBy(() -> field.withAllowed(List.of(blank)))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("allowed values must not be blank");
        }
        assertThatThrownBy(() -> field.withAllowed(List.of("A", "A", "\u00a0")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("duplicate allowed value 'A'");
    }

    @Test
    void nextLineInHeadersAndPrimaryKeyIsStillRefused() {
        // A value in an allowed list, but never a name (#300). Python refuses both in the same words.
        String fields = "fields: [{name: a, type: STRING}]\n";

        assertThatThrownBy(() -> EntitySchemas.parse("entity: e\nheaders: [\"\\u0085\"]\n" + fields, "s.yaml"))
                .isInstanceOf(SchemaFileException.class)
                .hasMessage("s.yaml: headers[0]: " + NOT_A_STRING);
        assertThatThrownBy(() -> EntitySchemas.parse(
                "entity: e\nheaders: [a]\nprimary_key: [\"\\u0085\"]\n" + fields, "s.yaml"))
                .isInstanceOf(SchemaFileException.class)
                .hasMessage("s.yaml: primary_key[0]: " + NOT_A_STRING);
    }

    private static final String STATUS = "[\"status\"]";
    private static final String STATUS_FIELD = "[{\"name\": \"status\", \"type\": \"STRING\"}]";
    private static final String NOT_BLANK = "must not be blank";

    /**
     * Blank names (#300), the same numbered table as Python's {@code NAME_MATRIX}: the document's entity,
     * headers, fields and one more key, then the file read or the whole message. A name is blank when it
     * holds only whitespace, the no-break spaces and U+0085 included; an allowed list keeps its own rule.
     */
    static Stream<Arguments> nameMatrix() {
        List<Arguments> rows = new ArrayList<>();
        int n = 1;
        for (String c : List.of("\\u0085", "\\u00a0", "\\u2007", "\\u202f")) {
            String name = "\"" + c + "\"";
            rows.add(refusedName(n++ + " entity " + c, name, STATUS, STATUS_FIELD, "", "entity: " + NOT_BLANK));
            rows.add(refusedName(n++ + " field and header " + c, "\"e\"", "[" + name + "]", field(name), "",
                    "headers[0]: " + NOT_A_STRING));
            rows.add(refusedName(n++ + " field only " + c, "\"e\"", STATUS, field(name), "",
                    "fields[0].name: " + NOT_BLANK));
            rows.add(refusedName(n++ + " header only " + c, "\"e\"", "[\"status\", " + name + "]", STATUS_FIELD, "",
                    "headers[1]: " + NOT_A_STRING));
            rows.add(refusedName(n++ + " primary key " + c, "\"e\"", STATUS, STATUS_FIELD,
                    "primary_key: [" + name + "]", "primary_key[0]: " + NOT_A_STRING));
        }
        SchemaField status = SchemaField.nullable("status", "STRING");
        rows.addAll(List.of(
                refusedName("21 entity of mixed blanks", "\" \\u0085\\u00a0\"", STATUS, STATUS_FIELD, "",
                        "entity: " + NOT_BLANK),
                refusedName("22 entity space", "\" \"", STATUS, STATUS_FIELD, "", "entity: " + NOT_BLANK),
                refusedName("23 entity empty", "\"\"", STATUS, STATUS_FIELD, "", "entity: " + NOT_BLANK),
                acceptedName("24 entity ending in U+0085", "\"A\\u0085\"", STATUS, STATUS_FIELD, "",
                        read("A\u0085", "1", null, status)),
                acceptedName("25 field starting with U+00A0", "\"e\"", "[\"\\u00a0A\"]", field("\"\\u00a0A\""), "",
                        read("e", "1", null, SchemaField.nullable("\u00a0A", "STRING"))),
                acceptedName("26 entity U+200B, not whitespace", "\"\\u200b\"", STATUS, STATUS_FIELD, "",
                        read("\u200b", "1", null, status)),
                refusedName("27 type", "\"e\"", STATUS, "[{\"name\": \"status\", \"type\": \"\\u0085\"}]", "",
                        "fields[0].type: " + NOT_BLANK),
                refusedName("28 masking strategy", "\"e\"", STATUS,
                        statusWith("\"masking\": {\"strategy\": \"\\u0085\"}"), "",
                        "fields[0].masking.strategy: " + NOT_BLANK),
                refusedName("29 partition key", "\"e\"", STATUS, STATUS_FIELD, "partition_key: \"\\u0085\"",
                        "partition_key: '\u0085' names no field"),
                acceptedName("30 version", "\"e\"", STATUS, STATUS_FIELD, "version: \"\\u0085\"",
                        read("e", "\u0085", null, status)),
                acceptedName("31 description", "\"e\"", STATUS, STATUS_FIELD, "description: \"\\u0085\"",
                        read("e", "1", "\u0085", status)),
                refusedName("32 a repeated header before a blank one", "\"e\"",
                        "[\"status\", \"status\", \"\\u0085\"]", STATUS_FIELD, "", "headers[2]: " + NOT_A_STRING),
                refusedName("33 a blank header and a blank field", "\"e\"", "[\"\\u0085\"]", field("\"\\u00a0\""), "",
                        "headers[0]: " + NOT_A_STRING),
                refusedName("34 an unknown header before a blank key", "\"e\"", "[\"status\", \"x\"]", STATUS_FIELD,
                        "primary_key: [\"\\u0085\"]", "headers[1]: header 'x' names no field"),
                acceptedName("35 allowed U+0085", "\"e\"", STATUS, statusWith("\"allowed\": [\"A\", \"\\u0085\"]"), "",
                        read("e", "1", null, status.withAllowed(List.of("A", "\u0085")))),
                refusedName("36 allowed U+00A0", "\"e\"", STATUS, statusWith("\"allowed\": [\"A\", \"\\u00a0\"]"), "",
                        "fields[0].allowed[1]: " + BLANK),
                refusedName("37 allowed repeat before a space", "\"e\"", STATUS,
                        statusWith("\"allowed\": [\"A\", \"A\", \" \"]"), "", "fields[0].allowed[2]: " + NOT_A_STRING),
                refusedName("38 primary key 0", "\"e\"", STATUS, STATUS_FIELD, "primary_key: [0]",
                        "primary_key[0]: " + NOT_A_STRING),
                refusedName("39 entity tab", "\"\\u0009\"", STATUS, STATUS_FIELD, "", "entity: " + NOT_BLANK),
                refusedName("40 field only U+001F", "\"e\"", STATUS, field("\"\\u001f\""), "",
                        "fields[0].name: " + NOT_BLANK),
                refusedName("41 header only tab", "\"e\"", "[\"status\", \"\\u0009\"]", STATUS_FIELD, "",
                        "headers[1]: " + NOT_A_STRING),
                refusedName("42 primary key U+001F", "\"e\"", STATUS, STATUS_FIELD, "primary_key: [\"\\u001f\"]",
                        "primary_key[0]: " + NOT_A_STRING),
                refusedName("43 an unknown key before a blank one", "\"e\"", STATUS, STATUS_FIELD,
                        "primary_key: [\"x\", \"\\u0085\"]", "primary_key[1]: " + NOT_A_STRING),
                refusedName("44 two blank fields", "\"e\"", STATUS, "[{\"name\": \"\\u0085\", \"type\": \"STRING\"},"
                        + " {\"name\": \"\\u0085\", \"type\": \"STRING\"}]", "", "fields[0].name: " + NOT_BLANK),
                acceptedName("45 field, header and key ending in U+0085", "\"e\"", "[\"A\\u0085\"]",
                        field("\"A\\u0085\""), "primary_key: [\"A\\u0085\"]",
                        new EntitySchemaFile(new EntitySchema("e", List.of(SchemaField.nullable("A\u0085", "STRING")),
                                "1", Optional.empty(), List.of("A\u0085"), Optional.empty()),
                                List.of("A\u0085"), EnvelopeSettings.defaults()))));
        return rows.stream();
    }

    private static String field(String name) {
        return "[{\"name\": " + name + ", \"type\": \"STRING\"}]";
    }

    private static String statusWith(String entry) {
        return "[{\"name\": \"status\", \"type\": \"STRING\", " + entry + "}]";
    }

    /** The file read for one field, its own header, and no primary key. */
    private static EntitySchemaFile read(String entity, String version, String description, SchemaField field) {
        return new EntitySchemaFile(new EntitySchema(entity, List.of(field), version, Optional.ofNullable(description),
                List.of(), Optional.empty()), List.of(field.name()), EnvelopeSettings.defaults());
    }

    private static Arguments acceptedName(String name, String entity, String headers, String fields, String more,
            EntitySchemaFile file) {
        return Arguments.of(name, namesDocument("yaml", entity, headers, fields, more),
                namesDocument("json", entity, headers, fields, more), file, null);
    }

    private static Arguments refusedName(String name, String entity, String headers, String fields, String more,
            String message) {
        return Arguments.of(name, namesDocument("yaml", entity, headers, fields, more),
                namesDocument("json", entity, headers, fields, more), null, message);
    }

    /** {@code more} is one more top-level entry, as {@code key: value}, or empty. */
    private static String namesDocument(String format, String entity, String headers, String fields, String more) {
        if (format.equals("yaml")) {
            return "entity: " + entity + "\nheaders: " + headers + "\nfields: " + fields + "\n" + more + "\n";
        }
        return "{\"entity\": " + entity + ", \"headers\": " + headers + ", \"fields\": " + fields
                + (more.isEmpty() ? "" : ", \"" + more.replaceFirst(": ", "\": ")) + "}";
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("nameMatrix")
    void nameMatrix(String name, String yaml, String json, EntitySchemaFile file, String message) {
        for (String text : List.of(yaml, json)) {
            assertThat(text).doesNotContain("\u0085");   // the parser would fold a raw one, testing nothing
            if (file != null) {
                assertThat(EntitySchemas.parse(text, "s.yaml")).isEqualTo(file);
            } else {
                assertThatThrownBy(() -> EntitySchemas.parse(text, "s.yaml"))
                        .isInstanceOf(SchemaFileException.class)
                        .hasMessage("s.yaml: " + message);
            }
        }
    }

    @Test
    void refusesARawNoBreakSpaceAsAName() {   // case 46: unquoted, so YAML only
        assertThatThrownBy(() -> EntitySchemas.parse(
                "entity: \u00a0\nheaders: [a]\nfields: [{name: a, type: STRING}]\n", "s.yaml"))
                .isInstanceOf(SchemaFileException.class)
                .hasMessage("s.yaml: entity: must not be blank");
    }

    @Test
    void loadsNextLineFromAStore() {
        String uri = "gs://schemas/accounts.schema.yaml";
        BlobStore store = new OneObjectStore(uri, document("yaml", "[\"A\", \"\\u0085\"]"));

        assertThat(EntitySchemas.load(uri, store).schema().fields())
                .containsExactly(SchemaField.nullable("status", "STRING").withAllowed(List.of("A", "\u0085")));
    }

    /** Each invalid file and the start of its message, after "s.yaml: ". */
    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            unknown type                | entity: e\\nheaders: [a]\\nfields: [{name: a, type: STRNG}]                         | fields[0].type: unknown type 'STRNG'
            duplicate field             | entity: e\\nheaders: [a]\\nfields: [{name: a, type: STRING}, {name: a, type: INT64}] | fields[1].name: duplicate field 'a'
            header naming no field      | entity: e\\nheaders: [a, b]\\nfields: [{name: a, type: STRING}]                     | headers[1]: header 'b' names no field
            field with no header        | entity: e\\nheaders: [a]\\nfields: [{name: a, type: STRING}, {name: b, type: STRING}] | fields[1]: field 'b' has no header
            duplicate header            | entity: e\\nheaders: [a, a]\\nfields: [{name: a, type: STRING}]                     | headers[1]: duplicate header 'a'
            missing entity              | headers: [a]\\nfields: [{name: a, type: STRING}]                                  | entity: is required
            blank entity                | entity: ' '\\nheaders: [a]\\nfields: [{name: a, type: STRING}]                     | entity: must not be blank
            missing headers             | entity: e\\nfields: [{name: a, type: STRING}]                                     | headers: is required
            empty headers               | entity: e\\nheaders: []\\nfields: [{name: a, type: STRING}]                        | headers: must list at least one header
            missing fields              | entity: e\\nheaders: [a]                                                         | fields: is required
            empty fields                | entity: e\\nheaders: [a]\\nfields: []                                              | fields: must be a non-empty list of fields
            missing field name          | entity: e\\nheaders: [a]\\nfields: [{type: STRING}]                                | fields[0].name: is required
            missing field type          | entity: e\\nheaders: [a]\\nfields: [{name: a}]                                     | fields[0].type: is required
            misspelt key                | entity: e\\nheaders: [a]\\nfields: [{name: a, type: STRING, requried: true}]       | fields[0]: unknown key 'requried'
            unknown top-level key       | entity: e\\nheader: [a]\\nfields: [{name: a, type: STRING}]                        | the file: unknown key 'header'
            required not a boolean      | entity: e\\nheaders: [a]\\nfields: [{name: a, type: STRING, required: maybe}]      | fields[0].required: must be true or false
            unknown classification      | entity: e\\nheaders: [a]\\nfields: [{name: a, type: STRING, classification: secret}] | fields[0].classification: unknown classification 'secret'
            unknown masking strategy    | entity: e\\nheaders: [a]\\nfields: [{name: a, type: STRING, masking: shred}]       | fields[0].masking: unknown masking strategy 'shred'
            masking without a strategy  | entity: e\\nheaders: [a]\\nfields: [{name: a, type: STRING, masking: {salt: x}}]   | fields[0].masking.strategy: is required
            range missing max           | entity: e\\nheaders: [a]\\nfields: [{name: a, type: INT64, range: {min: 1}}]       | fields[0].range.max: is required
            range upside down           | entity: e\\nheaders: [a]\\nfields: [{name: a, type: INT64, range: {min: 5, max: 1}}] | fields[0].range: max (1.0) must be >= min (5.0)
            primary key naming no field | entity: e\\nheaders: [a]\\nfields: [{name: a, type: STRING}]\\nprimary_key: [b]     | primary_key[0]: 'b' names no field
            header YAML reads as a bool | entity: e\\nheaders: [on]\\nfields: [{name: a, type: STRING}]                      | headers[0]: must be a non-blank string
            not a mapping               | - just a list                                                                  | the file: must be a mapping
            allowed on a non-STRING field | entity: e\\nheaders: [a]\\nfields: [{name: a, type: INT64, allowed: [1, 2]}] | fields[0].allowed: allowed values are for STRING fields, and 'a' is INT64
            allowed empty               | entity: e\\nheaders: [a]\\nfields: [{name: a, type: STRING, allowed: []}]       | fields[0].allowed: must be a non-empty list of values
            allowed not a list          | entity: e\\nheaders: [a]\\nfields: [{name: a, type: STRING, allowed: A}]        | fields[0].allowed: must be a non-empty list of values
            allowed value YAML reads as a number | entity: e\\nheaders: [a]\\nfields: [{name: a, type: STRING, allowed: [A, 01]}] | fields[0].allowed[1]: must be a non-blank string
            duplicate allowed value     | entity: e\\nheaders: [a]\\nfields: [{name: a, type: STRING, allowed: [A, I, A]}] | fields[0].allowed[2]: duplicate value 'A'
            """)
    void refuses(String name, String yaml, String message) {
        assertThatThrownBy(() -> EntitySchemas.parse(yaml.replace("\\n", "\n"), "s.yaml"))
                .isInstanceOf(SchemaFileException.class)
                .hasMessageStartingWith("s.yaml: " + message);
    }

    @Test
    void refusesTextThatIsNotYaml() {
        assertThatThrownBy(() -> EntitySchemas.parse("entity: [unclosed", "s.yaml"))
                .isInstanceOf(SchemaFileException.class)
                .hasMessageStartingWith("s.yaml: not valid YAML or JSON");
    }

    @Test
    void refusesADuplicateKey() {
        assertThatThrownBy(() -> EntitySchemas.parse("entity: a\nentity: b\nheaders: [x]\n"
                + "fields: [{name: x, type: STRING}]\n", "s.yaml"))
                .isInstanceOf(SchemaFileException.class)
                .hasMessageStartingWith("s.yaml: not valid YAML or JSON");
    }

    @Test
    void refusesAComplexKey() {
        assertThatThrownBy(() -> EntitySchemas.parse("? [a]\n: x\n", "s.yaml"))
                .isInstanceOf(SchemaFileException.class)
                .hasMessageStartingWith("s.yaml: ");
    }

    @Test
    void refusesAFileThatIsNotUtf8(@TempDir Path dir) throws Exception {
        Path path = dir.resolve("bad.schema.yaml");
        Files.write(path, new byte[] {'e', 'n', 't', 'i', 't', 'y', ':', ' ', (byte) 0xFF});

        assertThatThrownBy(() -> EntitySchemas.load(path.toString(), null))
                .isInstanceOf(SchemaFileException.class)
                .hasMessageStartingWith(path + ": cannot read the schema file");
    }

    @Test
    void refusesARemoteFileThatIsNotUtf8() {
        BlobStore store = new OneObjectStore("gs://s/bad.schema.yaml", new byte[] {'e', ':', ' ', (byte) 0xFF});

        assertThatThrownBy(() -> EntitySchemas.load("gs://s/bad.schema.yaml", store))
                .isInstanceOf(SchemaFileException.class)
                .hasMessageStartingWith("gs://s/bad.schema.yaml: cannot read the schema file: not UTF-8");
    }

    @Test
    void refusesAFileUriWithNoPath() {
        assertThatThrownBy(() -> EntitySchemas.load("file:relative.schema.yaml", null))
                .isInstanceOf(SchemaFileException.class)
                .hasMessageStartingWith("file:relative.schema.yaml: cannot read the schema file");
    }

    /** A store holding one object; any other URI is missing, as the BlobStore contract says. */
    private record OneObjectStore(String uri, byte[] bytes) implements BlobStore {
        OneObjectStore(String uri, String text) {
            this(uri, text.getBytes(StandardCharsets.UTF_8));
        }

        @Override
        public byte[] get(String u) {
            if (!uri.equals(u)) {
                throw new UncheckedIOException(new FileNotFoundException(u));
            }
            return bytes;
        }

        @Override public InputStream openInput(String u) { throw new UnsupportedOperationException(); }
        @Override public OutputStream openOutput(String u) { throw new UnsupportedOperationException(); }
        @Override public void put(String u, byte[] data) { throw new UnsupportedOperationException(); }
        @Override public Iterator<String> list(String prefix) { throw new UnsupportedOperationException(); }
        @Override public boolean exists(String u) { return uri.equals(u); }
        @Override public BlobMetadata head(String u) { throw new UnsupportedOperationException(); }
        @Override public void delete(String u) { throw new UnsupportedOperationException(); }
        @Override public void copy(String src, String dst) { throw new UnsupportedOperationException(); }
    }

}
