---
name: change-persistence-or-rest
description: Change how the Ikasan dashboard stores or searches data in MongoDB or Solr, or add or change a REST endpoint. Use for work under persistence/ or rest/.
---

# Change persistence or the REST api

**Use this when** the change is to how data is stored or found, or to an endpoint under `/rest`.

Paths are under `ikasaneip/`.

## Part A: persistence

The dashboard runs on MongoDB **or** Solr. Each kind of data has two data access classes that must give the same answers:

| | MongoDB | Solr |
|---|---|---|
| Module | `persistence/mongo/` | `persistence/solr/solr-client/` |
| Class names | `Mongo<Thing>DaoImpl` | `Solr<Thing>DaoImpl` |
| Tests | beside each, `...DaoImplTest`; they start a MongoDB in Docker | beside each, `...DaoImplTest` |

### Steps

1. **Find both classes** for the data you are changing. Search for `<Thing>DaoImpl`.
2. **Read how the other one does it** before changing either. Most faults found in this project were one datastore doing what the other did not:
   - a search term of several words: Solr matched each word, MongoDB matched the whole text as one;
   - a filter on a field: Solr asked for `field:*` and so left out every document without the field;
   - a value with `-`, `@` or a space: Solr splits it into words.
3. **Make the change in both**, unless the fault is in one only.
4. **Add a unit test to each class's test**, with the case that differs: several words, a missing field, a hyphen. A test of the changed behaviour that passes on one datastore is half a test.
   ```bash
   mvn -Pall test -pl persistence/mongo -Dtest=<TestClass>
   mvn -Pall test -pl persistence/solr/solr-client -Dtest=<TestClass>
   ```
5. **Install what you changed**, so the dashboard build picks it up:
   ```bash
   mvn -Pall install -pl persistence/mongo -DskipTests
   mvn -Pall install -pl persistence/solr/solr-client -DskipTests
   ```
6. **Rebuild the dashboard jar and run the end-to-end tests that use the data on both datastores** (`skills/build-and-run/SKILL.md`).

### Things to know

- **MongoDB's search index is about a second behind a write.** Text search goes through Atlas Search. Code that reads back what it has just written must query the collection, not search. `MongoSchedulerJobInstanceDaoImpl` shows both.
- **A new field** needs adding to the Solr schema (`persistence/solr/solr-distribution/src/main/resources/ikasan/conf/`), and to the MongoDB index definitions if it is searched or filtered (`persistence/mongo/src/main/resources/mongo/indexes/`).
- **The test harness keeps a copy of the Solr configset** (`test-harness/src/main/resources/harness-defaults/solr-conf/`), so that it builds in its own folder. After changing the configset, copy it over the harness's: `cp -R persistence/solr/solr-distribution/src/main/resources/ikasan/conf/ test-harness/src/main/resources/harness-defaults/solr-conf/`. The audit reports the copy when it differs. The MongoDB index definitions need no copy: the harness takes them from the installed `ikasan-mongo` jar, so install `persistence/mongo` after changing them.
- **The data a new dashboard starts with** (users, roles, policies) is in `persistence/persistence-initialisation/`. The end-to-end expectations for the administration grids are a copy of it: change both together.

## Part B: a REST endpoint

Controllers are in `rest/rest-dashboard/src/main/java/org/ikasan/rest/dashboard/`. The scheduler's are in `job-orchestration/rest/rest-dashboard/`.

### Steps

1. **Put the endpoint under `/rest`.** Tokens are only read for addresses under `/rest` (`JwtRequestFilter`). An endpoint anywhere else is not authenticated unless it does so itself.
2. **Say who may call it**, on the method:
   ```java
   @PreAuthorize("hasAnyAuthority('ALL','WebServiceAdmin')")
   ```
   **Ask the person** which authorities, if it is not the same as its neighbours.
3. **Answer bad input with 400** and a message that says what was wrong, not with 500.
4. **Add a unit test** beside the controller's others (`rest/rest-dashboard/src/test/java/...`).
5. **Install the module**: `mvn -Pall install -pl rest/rest-dashboard -DskipTests`.
6. **Add it to the contract** the end-to-end tests check, `test-harness/expectations/rest/endpoints.yaml`: one scenario per read endpoint. The test then checks the answer, that a call without a token gets 401, and that a user without a REST authority gets 403.
   ```yaml
   - name: modules
     input: { method: GET, path: /rest/modules }
   ```
   An endpoint that changes data gets a test in `RestRoundTripIT` instead: do the change, then read it back.
7. Then follow `skills/keep-the-test-harness-current/SKILL.md` from step 3.

## Common mistakes

- **Changing one datastore's class and not the other's.**
- **Testing on one datastore.**
- **Forgetting to install the module**, so the dashboard runs the old code.
- **An endpoint outside `/rest`** that is reachable without a token.
- **A test of an endpoint that checks only the status.** Read the change back.
