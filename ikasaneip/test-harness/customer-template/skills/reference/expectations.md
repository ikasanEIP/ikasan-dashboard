# Reference: expectation files

An expectation file is YAML under `expectations/`. Each test of the harness reads one file (or one folder). A test whose file is missing is skipped, so write only the files you have data for.

## Which file is which

| File | Checks | Skill |
|---|---|---|
| `expectations/search/wiretap.yaml`, `error.yaml`, `exclusion.yaml`, `replay.yaml` | searches of one event type | write-search-expectations |
| `expectations/search/combined.yaml` | searches of several event types together | write-search-expectations |
| `expectations/search/event-details.yaml` | the dialog an event opens, and exports | write-search-expectations |
| `expectations/search/event-life-id.yaml` | the event life view of one event | write-search-expectations |
| `expectations/scheduler/plan-runs/*.yaml` | runs of job plans (format: `plan-runs.md`) | write-job-plan-runs |
| `expectations/access/views.yaml`, `expectations/access/search.yaml` | what each persona may open and search | write-access-expectations |
| `expectations/auth/login.yaml`, `expectations/auth/deep-links.yaml` | login and links | already written; leave them |

## The shape of a file

```yaml
# a comment saying what the file checks and which data it is for
scenarios:
  - name: all wiretaps in the last day      # unique in the file; shown in the report
    input:  { ... }                          # what the test does
    expect: { ... }                          # what must be true afterwards
```

Optional keys of a scenario: `tags: [a, b]`, `skip: "reason"` (the scenario is not run), `backends: [mongo]` (only on that datastore).

A top-level `defaults:` gives every scenario of the file the same starting `input` or `expect`:

```yaml
defaults:
  input: { from: "{{now-1d}}", to: "{{now+1h}}" }
```

## Time tokens

Data and expectations never hold fixed dates. They hold tokens, worked out when the run starts, so the data is always recent.

| Token | Means |
|---|---|
| `{{now}}` | the moment the run started |
| `{{now-5m}}`, `{{now+1h}}`, `{{now-1d}}` | that moment minus or plus an amount; units `s` `m` `h` `d` `w` |
| `{{today@09:30}}` | today at that time |
| `{{now-5m\|table}}` | the same time **as a grid shows it**. Use this form for every time in `rows` and in dialog fields |

`describe dataset` prints each event's time already in the `|table` form. Copy it.

Always put a token in double quotes: `"{{now-5m|table}}"`.

## Search scenarios (`expectations/search/*.yaml`)

```yaml
scenarios:
  - name: all wiretaps in the last day
    input: { from: "{{now-1d}}", to: "{{now+1h}}", types: [wiretap], term: "" }
    expect:
      total: 2
      rowsExact: true
      rows:
        - { "Entity Type": wiretap, "Module Name": orders-module, "Flow Name": Inbound Orders, "Component Name": orderConsumer, "Event Id / Error URI": ORD-0001, "Timestamp": "{{now-5m|table}}" }
        - { "Entity Type": wiretap, "Module Name": orders-module, "Flow Name": Inbound Orders, "Component Name": orderProducer, "Event Id / Error URI": ORD-0002, "Timestamp": "{{now-10m|table}}" }
```

`input`:
| Key | Meaning |
|---|---|
| `from`, `to` | the search window. Use `"{{now-1d}}"` and `"{{now+1h}}"` unless a scenario is about the window |
| `types` | the event types searched: any of `wiretap`, `error`, `exclusion`, `replay` |
| `term` | the search text; `""` for none |
| `filters` | a filter typed into a grid column after the search, e.g. `{ moduleName: orders-module }` |

`expect` (use the ones that apply):
| Key | Meaning |
|---|---|
| `total` | exactly this many events found by the search. Column filters do **not** change it: leave `total` out of a scenario that uses `filters` |
| `minTotal` | at least this many |
| `rows` | grid rows that must be there |
| `rowsExact: true` | the grid holds exactly `rows` and nothing else |
| `onlyTypes` | every row is one of these types |
| `visibleText` | these texts appear in the grid |

**Rules for `rows`**
- A row gives a value for **every** column: `Entity Type`, `Module Name`, `Flow Name`, `Component Name`, `Event Id / Error URI`, `Timestamp`. A row with a column missing fails the test.
- Copy each row whole from the `row:` lines of `describe dataset`. Do not build rows by hand.
- For an error or an exclusion the id column is `<event id> / <error uri>`. For an exclusion or a replay event the component is `not applicable`. `describe dataset` already prints them that way.

**Rules for `term`**
- Choose a whole word that appears in the payload of the events you expect and in the payload of no other event of the `types` the scenario searches. Check by reading the payloads in `describe dataset`.
- Do not use a term with a hyphen, such as `ORD-0001`. The search splits it into `ORD` and `0001`, and `ORD` matches every event.

## Event dialogs and exports (`expectations/search/event-details.yaml`)

The scenario **names are fixed**. The test looks them up by name. Leave out a scenario you have no data for; it is skipped.

```yaml
scenarios:
  - name: wiretap dialog
    input: { type: wiretap, row: "{{now-5m|table}}", title: "Wiretap ORD-0001" }
    expect:
      fields: { "Module Name": orders-module, "Flow Name": Inbound Orders, "Component Name": orderConsumer, "Date/Time": "{{now-5m|table}}" }
      eventLifeIdLink: ORD-0001
      payload: "<order><id>1001</id><priority>standard</priority></order>"
      xml: true

  - name: export
    input: { from: "{{now-1d}}", to: "{{now+1h}}", types: [wiretap, error] }
    expect:
      eventIds: [ORD-0001, ORD-0002, ORD-0003]

  - name: nothing to export
    input: { from: "{{now-3d}}", to: "{{now-2d}}", types: [wiretap, error] }
```

| Scenario name | `input` | `expect` |
|---|---|---|
| `wiretap dialog` | `type: wiretap`, `row`, `title` | `fields`, `eventLifeIdLink`, `payload`, `xml` |
| `error dialog` | `type: error`, `row`, `title` | `fields`, `errorDetail`, `payload`, `xml` |
| `exclusion dialog` | `type: exclusion`, `row`, `title` | `payload`, `errorDetail`, `xml` |
| `export` | a search (`from`, `to`, `types`) | `eventIds`: the event id of **every** event that search finds; optional `csv`, `zip` |
| `nothing to export` | a search that finds nothing | none |

Copy from the event's `dialog:` block in `describe dataset`: `row` is `openRowBy`, and `title`, `fields`, `eventLifeIdLink`, `errorDetail`, `payload`, `xml` have the same names.

## Event life view (`expectations/search/event-life-id.yaml`)

```yaml
scenarios:
  - name: wiretap event by event life id
    input: { eventLifeId: ORD-0001 }
    expect:
      minTotal: 1
      rowsExact: false
      rows:
        - { "Entity Type": wiretap, "Module Name": orders-module, "Flow Name": Inbound Orders, "Component Name": orderConsumer, "Event Id / Error URI": ORD-0001, "Timestamp": "{{now-5m|table}}" }
```

Always use `minTotal` and `rowsExact: false` here. The id is searched as text, and other events that share part of the id may be found too.

## Access (`expectations/access/*.yaml`)

`views.yaml` has two parts. Copy the `views:` list from `skills/reference/access-views.yaml` without changing it: it is the list of the dashboard's views. Then add one scenario per persona, named after the persona, listing the routes it may open:

```yaml
scenarios:
  - { name: orders-reader, expect: { views: ["", Search] } }
```

`search.yaml`, one scenario per persona. Every key of `expect` is optional:

```yaml
scenarios:
  - name: an orders reader sees only the orders module
    input: { persona: orders-reader }
    expect:
      types: [wiretap, error]              # the event types it may search, in this order: wiretap, error, exclusion, replay
      total: 3                             # events it finds searching every type it may, over the last day
      onlyModules: [orders-module]         # every event found is of one of these modules
      exclusions: { total: 0, actions: false }                                   # searching exclusions alone
      replays: { actions: false, row: RPL-0001, title: "Replay RPL-0001" }       # are the replay actions offered?
```
