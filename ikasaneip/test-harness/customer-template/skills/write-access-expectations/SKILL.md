---
name: write-access-expectations
description: Write what each persona of data/personas.yaml may open and search. Use when personas were added or changed, or when `describe` lists gaps under expectations/access.
---

# Write access expectations for personas

**Use this when** `data/personas.yaml` was added or changed, or `describe` lists a gap under `expectations/access/`.

**You write** `expectations/access/views.yaml` and `expectations/access/search.yaml`. You change nothing else.

**Format reference:** `skills/reference/expectations.md`, section "Access".

A persona is a test user with a set of policies. These expectations state what that user **should** be allowed to do. That is a decision about access, so most of it comes from the person, not from the data.

The harness writes the personas, as users and roles, into the dashboard's datastore when a test first needs one. With Docker that dashboard is a throwaway one. Without Docker (`remote-solr`, `remote-mongo`) it is the person's installed test dashboard: the personas are added to its own users and roles, and stay there between runs. Say so in your report when the project runs without Docker.

## Steps

### 1. Read the personas and the data

```bash
mvn -q exec:java -Dexec.args="describe personas"
mvn -q exec:java -Dexec.args="describe dataset"
```

For each persona note its `description`, its `policies`, its `modules`, and the block `readFromThePolicyNames`. That block is a reading of the policy names. Treat it as a starting point, not as fact.

### 2. Ask the person what each persona may do

**Ask the person**, persona by persona, and write the answers down:

1. Which views may it open? Offer the routes of `skills/reference/access-views.yaml`. Every persona that can log in to the dashboard opens `""`.
2. Which event types may it search: `wiretap`, `error`, `exclusion`, `replay`?
3. Does it see every module, or only some? Which?
4. May it resubmit or ignore exclusions? May it replay?

If you cannot ask, use the persona's `description` and `readFromThePolicyNames`, write only what they state plainly, and say in your report that the expectations are your reading and need confirming.

### 3. Write `expectations/access/views.yaml`

1. Copy the whole `views:` list from `skills/reference/access-views.yaml` to the top of the file. Do not change it.
2. Add `scenarios:` with one entry per persona. The `name` is the persona's name exactly. `views` lists the routes it may open, as written in the `views:` list.

```yaml
views:
  # ... the list, copied unchanged ...

scenarios:
  - { name: orders-reader, expect: { views: ["", Search] } }
```

Run:

```bash
mvn -q exec:java -Dexec.args="validate"
```

### 4. Write `expectations/access/search.yaml`

One scenario per persona that may open `Search`. Work out the numbers from `describe dataset`:

- `types`: the answer to question 2, in the order `wiretap`, `error`, `exclusion`, `replay`.
- `total`: the events it finds searching all its types. From `totals.byModule`, add up the counts of its types over the modules it sees. Every module: use `totals.byType`. No module: `0`.
- `onlyModules`: when it sees only some modules, those modules.
- `exclusions` / `replays`: only when it may search that type. `actions` is the answer to question 4. Give `row` and `title` from the `dialog:` block of the first exclusion or replay event it can see (`openRowBy` and `title`).

```yaml
scenarios:
  - name: an orders reader sees only the orders module
    input: { persona: orders-reader }
    expect:
      types: [wiretap, error]
      total: 3
      onlyModules: [orders-module]
```

Run `validate`.

### 5. Finish

Run `describe` again: no `gaps` line should name `expectations/access/`. Tell the person what you wrote, and which answers were theirs and which were your reading.

## Common mistakes

- **Editing the `views:` list.** It describes the dashboard. Copy it unchanged.
- **A scenario name that is not the persona's name** in `views.yaml`.
- **Deciding access from the policy names alone.** A failing access test then means nothing: nobody said what was intended.
- **A `total` that counts modules the persona cannot see.**
