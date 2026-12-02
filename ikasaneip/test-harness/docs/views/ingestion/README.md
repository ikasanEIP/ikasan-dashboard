![IKASAN](../../../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Ingestion

| | |
|---|---|
| **Route** | `PUT /rest/harvest/...` |
| **What it is** | Data sent to the dashboard as modules send it: wiretaps, errors, exclusions, replay events and system events. |
| **How a user gets here** | Users do not: modules send this data over REST. Users then find it in [`Search`](../Search/README.md) and in the audit view, [`adminSearchView`](../adminSearchView/README.md). |

These tests send data to the harvest endpoints and check that it arrives where users look for it, unchanged.

## Tests

6 test methods.

### `ingest/IngestionIT`

Data sent over REST arrives in search and its dialogs, and in the audit view. Everything sent belongs to the module `ingest-module` and its flow `Ingest Flow`; the module's documents are removed from the store before and after the class. A fake module is started for the class as the target of the replay.

#### `wiretapsSentByAModuleCanBeSearchedAndOpened`

Sends two wiretaps with `PUT /rest/harvest/wiretaps`. A wiretap search of the last hour, narrowed to the module, is repeated until it shows two rows: they must carry the module, flow, component and event id of the two wiretaps. The test opens the first one: the dialog `Wiretap ING-W-001` must show the component `ingestConsumer` and exactly the event that was sent.

- **Tags:** `ingest`, `search`, `mutating`, `smoke`

#### `anErrorAndTheExclusionMadeForItCanBeSearchedAndOpened`

Sends an error with the action `ExcludeEvent` with `PUT /rest/harvest/errors`, and an exclusion that names that error's URI with `PUT /rest/harvest/exclusions`. The error search must find one row, and its dialog `Error ING-ERR-001` must show the error action, the exception class and the error details. The exclusion search must find one row, and its dialog `Exclusion ING-E-001` must show the action of the error it was made for and exactly the excluded event that was sent.

- **Tags:** `ingest`, `search`, `mutating`

#### `aHarvestedReplayEventReplaysTheBytesTheModuleSent`

Sends a replay event whose payload holds a character outside ASCII (`café`) with `PUT /rest/harvest/replay`. The replay search must find it, and its dialog `Replay ING-R-001` must show the payload. The test clicks `Replay`, fills in the fake module's URL, the REST username and password and a comment, and submits. The notification `replay complete` must be shown, and the fake module must receive one call to `/rest/replay` whose event, decoded from base64, is exactly the payload sent, with the module and flow names.

- **Tags:** `ingest`, `search`, `mutating`

#### `systemEventsSentByAModuleAreAudited`

Sends a system event of the actor `modulebot` with `PUT /rest/harvest/systemevents`. The audit view's search of today, filtered by that actor, is repeated until it finds something. It must show exactly one row: the actor `modulebot`, the context `Ingest Flow` and the event `Flow stopped by modulebot`.

- **Tags:** `ingest`, `search`, `mutating`

#### `theAuditActorFilterFindsNamesWithAHyphen`

Sends a system event of the actor `ingest-bot`. The audit view's search of today, filtered by `ingest-bot`, must show exactly one row, with that actor.

- **Tags:** `ingest`, `search`, `mutating`

#### `harvestingRefusesMalformedDataAndCallersWithoutRestAccess`

Sends a body that is not JSON to `PUT /rest/harvest/wiretaps`: the answer must be 400, with a message that the batch insert of wiretap events failed. A call without a token to each of the five harvest endpoints (`wiretaps`, `errors`, `exclusions`, `replay`, `systemevents`) must be answered 401. A call to `PUT /rest/harvest/wiretaps` as `access-reader`, a persona without a REST authority, must be answered 403.

- **Tags:** `ingest`, `search`, `mutating`

## Also exercised by

- [`rest-api`](../rest-api/README.md): `RestRoundTripIT` sends flow invocation metrics with `PUT /rest/harvest/metrics` and reads them back.

## Not covered

Nothing known.
