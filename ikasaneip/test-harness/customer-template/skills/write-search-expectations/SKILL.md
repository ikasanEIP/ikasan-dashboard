---
name: write-search-expectations
description: Write the search, event dialog and event life expectations for a dataset under data/baseline. Use when a dataset was added or changed, or when `describe` lists gaps under expectations/search.
---

# Write search expectations for a dataset

**Use this when** a dataset under `data/baseline/` was added or changed, or `describe` lists a gap under `expectations/search/`.

**You write** files under `expectations/search/`. You change nothing else.

**Format reference:** `skills/reference/expectations.md`. Read its sections "Time tokens", "Search scenarios", "Event dialogs and exports" and "Event life view" before step 3.

## Steps

### 1. See what there is

```bash
mvn -q exec:java -Dexec.args="describe"
```

Note the line `datasetLoadedByRuns`: that is the dataset the tests run on. Note the `gaps` lines that name `expectations/search/`.

If the dataset you were asked about is not the one in `datasetLoadedByRuns`, **ask the person** whether `seed.dataset` in `config/harness.yaml` should change. Do not change it yourself.

These expectations hold only when a run loads that dataset into an otherwise empty datastore: `total` and `rowsExact` count every event there is. That is so with Docker and without it (`remote-solr`, `remote-mongo`). It is not so in the `external` environment, which loads nothing: if the project runs there, **tell the person** that these expectations will not hold, before you write them.

### 2. Read the dataset as the dashboard shows it

```bash
mvn -q exec:java -Dexec.args="describe dataset"
```

The output has:
- `totals.byType`: how many events of each type. These are your `total` values.
- `totals.byModule`: how many per module and type.
- `events`: for each event, a `row:` line (the grid row, ready to copy) and a `dialog:` block.

Keep this output. Every value you write comes from it.

### 3. Write one file per event type that has events

For each type in `totals.byType` among `wiretap`, `error`, `exclusion`, `replay`, write `expectations/search/<type>.yaml` with these scenarios:

**a. All events of the type.** Always.

```yaml
scenarios:
  - name: all wiretaps in the last day
    input: { from: "{{now-1d}}", to: "{{now+1h}}", types: [wiretap], term: "" }
    expect:
      total: 2            # totals.byType.wiretap
      rowsExact: true
      rows:
        # one line per event of the type: copy every `row:` line of that type from describe dataset
        - { "Entity Type": wiretap, "Module Name": orders-module, "Flow Name": Inbound Orders, "Component Name": orderConsumer, "Event Id / Error URI": ORD-0001, "Timestamp": "{{now-5m|table}}" }
        - { "Entity Type": wiretap, "Module Name": orders-module, "Flow Name": Inbound Orders, "Component Name": orderProducer, "Event Id / Error URI": ORD-0002, "Timestamp": "{{now-10m|table}}" }
```

Check: the number of `rows` equals `total`, and equals `totals.byType` for the type.

**b. One search by a word of a payload.** When you can find a suitable word.

Read the `payload` of each event of the type. Find a whole word that is in the payload of one event of that type (or a few) and in the payload of no other event **of that type**. The scenario searches that type only, so events of other types do not matter. No hyphen in the word.

```yaml
  - name: wiretaps by a word of the payload
    input: { from: "{{now-1d}}", to: "{{now+1h}}", types: [wiretap], term: "urgent" }
    expect:
      total: 1
      rowsExact: true
      rows:
        - { "Entity Type": wiretap, "Module Name": orders-module, "Flow Name": Inbound Orders, "Component Name": orderProducer, "Event Id / Error URI": ORD-0002, "Timestamp": "{{now-10m|table}}" }
```

If no word qualifies, leave this scenario out. Do not guess.

**c. One scenario per module, with a column filter.** Only when `totals.byModule` has more than one module for the type.

```yaml
  - name: wiretaps of the orders module
    input: { from: "{{now-1d}}", to: "{{now+1h}}", types: [wiretap], term: "", filters: { moduleName: orders-module } }
    expect:
      rowsExact: true     # no `total`: a column filter does not change the total
      rows:
        # the `row:` lines of the type whose Module Name is that module
```

Then run:

```bash
mvn -q exec:java -Dexec.args="validate"
```

It must end with `nothing wrong found`. If it reports a problem, fix that file before writing the next one.

### 4. Write `expectations/search/combined.yaml`

Only when the dataset has two or more event types.

```yaml
scenarios:
  - name: every event type together
    input: { from: "{{now-1d}}", to: "{{now+1h}}", types: [wiretap, error], term: "" }   # every type the dataset has
    expect:
      total: 3            # the sum of totals.byType over those types
      onlyTypes: [wiretap, error]
      rowsExact: true
      rows:
        # every `row:` line of those types
```

If the total is more than about 30, leave out `rowsExact` and `rows` and keep `total` and `onlyTypes`. The per-type files already check every row.

Run `validate`.

### 5. Write `expectations/search/event-details.yaml`

The scenario names are fixed (see the reference). Write the ones you have data for:

| Scenario | Write it when | Take the values from |
|---|---|---|
| `wiretap dialog` | there is a wiretap | the `dialog:` block of the first wiretap |
| `error dialog` | there is an error | the `dialog:` block of the first error |
| `exclusion dialog` | there is an exclusion | the `dialog:` block of the first exclusion |
| `export` | there is a wiretap or an error | `eventIds`: the `eventId` of **every** wiretap and error |
| `nothing to export` | always | copy it from the reference unchanged |

For a dialog scenario: `input.row` is the block's `openRowBy`, `input.title` is its `title`, and `fields`, `eventLifeIdLink`, `errorDetail`, `payload` and `xml` go under `expect` as they are printed. Leave out `errorMessage`: no scenario uses it.

Run `validate`.

### 6. Write `expectations/search/event-life-id.yaml`

One scenario for the first wiretap, and one for the first error if there is one. Use the event's `eventId` and its `row:` line, with `minTotal: 1` and `rowsExact: false` (see the reference).

Run `validate`.

### 7. Finish

```bash
mvn -q exec:java -Dexec.args="describe"
```

No `gaps` line should name `expectations/search/` any more. Tell the person which files you wrote and how many scenarios each has. To run them, follow `skills/check-and-run/SKILL.md`.

## Common mistakes

- **A row built by hand.** Copy the whole `row:` line. A missing or misspelt column fails the test.
- **A time without `|table`.** In `rows` and `fields`, times are written `"{{now-5m|table}}"`.
- **`total` with `filters`.** Leave `total` out of a scenario that uses `filters`.
- **A search term with a hyphen**, or one that is in more payloads than you listed.
- **Changing a fixed scenario name** in `event-details.yaml`.
- **Writing a file for a type with no events.** Skip it; the test is skipped too.
