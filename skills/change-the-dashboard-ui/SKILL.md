---
name: change-the-dashboard-ui
description: Add or change a view, dialog, grid, menu item or text of the Ikasan dashboard. Use for any change under visualisation/dashboard that a user sees.
---

# Change the dashboard's user interface

**Use this when** the change is something a user sees: a view, a dialog, a grid, a button, a menu item, a text.

Paths are under `ikasaneip/visualisation/dashboard/src/main/`. See `skills/reference/project-map.md` for where things are.

## Steps

### 1. Find the code

- A view has `@Route("<address>")` on its class. To find the view of an address: search for `@Route(value = "<address>"`.
- A text on the screen comes from `resources/ikasanapp_en.properties`. Search that file for the text to get its key, then search the Java for the key.
- The README of the view in `ikasaneip/test-harness/docs/views/<address>/README.md` says what the view is for and what is tested. Read it before changing the view.

### 2. Make the change, keeping to these four conventions

**a. Every text goes through the translation files.** No text is written in Java.
```java
new Button(getTranslation("button.save", UI.getCurrent().getLocale()));
```
Add the key to `ikasanapp_en.properties` **and** to `ikasanapp_ja.properties`. If you cannot translate it, put the English text in the Japanese file and say so in your report: a missing key shows the user the raw key.

**b. Anything a test will use gets a stable id.**
```java
saveButton.setId("jobPlanUploadSaveButton");
```
Give an id to each new button, field, grid, tab and dialog a user acts on or reads. Name it for what it is, in camel case. **Do not change or remove an existing id**: tests find elements by them.

**c. A view checks the user's authorities on entry.** A new view with a route needs this, with the authorities that suit it from `ui/util/SecurityConstants.java`:
```java
@Override
public void beforeEnter(BeforeEnterEvent beforeEnterEvent)
{
    if(!ComponentSecurityVisibility.hasAuthorisation(SecurityConstants.USER_ADMINISTRATION_ADMIN,
        SecurityConstants.USER_ADMINISTRATION_WRITE, SecurityConstants.USER_ADMINISTRATION_READ,
        SecurityConstants.ALL_AUTHORITY)) {
        DashboardContextNavigator.navigateToLandingPage(beforeEnterEvent);
        return;
    }
}
```
- A view that takes a parameter (a deep link such as `exclusion/<id>`) needs the check too. It shows the same data as the screen that normally leads to it, so it needs the same authorities, and the same limit to the user's modules. `ui/general/component/HospitalView.java` is the example.
- **Ask the person** which authorities may open a new view. Do not guess. If you cannot ask, leave the view without the check, and report it as unfinished: the view must not be released until it has one. Its access test (`skills/keep-the-test-harness-current/SKILL.md`) waits on the same answer.
- A view that is open to every logged in user on purpose says so in the comment on its class, in these words, which the audit looks for: `Open to every logged in user on purpose`, followed by the reason. Write this only when the person has said so.

**d. A menu item is shown only to users who may open the view.** In `ui/layout/IkasanAppLayout.java`, a new item gets an id and the same authorities as its view:
```java
this.userManagementMenuItem.setId("userManagementMenuItem");
this.userManagementMenuItem.setVisible(ComponentSecurityVisibility.hasAuthorisation(...));
```

### 3. Tell the user what happened

An action that saves, deletes or fails reports it with `NotificationHelper.showUserNotification(...)` or `showErrorNotification(...)`, with a translated text. Report success only when the action succeeded: do not show a success message after an error.

### 4. Run the dashboard module's own tests

```bash
cd ikasaneip
mvn -Pall test -pl visualisation/dashboard -Dtest=<TestClass>
```
The tests for the user interface are under `src/test/java/org/ikasan/dashboard/ui/`. If a test there covers what you changed, update it. A new view gets a test class beside those of its neighbours (each administration view has a `<View>Test`); copy the nearest one. They take ids from the code, which is one more reason not to rename an id.

### 5. Bring the end-to-end tests in line

Follow `skills/keep-the-test-harness-current/SKILL.md`. For a change a user sees, there is always something to do there, even if it is only confirming that the tests of the view still pass.

## Common mistakes

- **A new view with no authority check.** This has been found three times in this project.
- **A deep link with a weaker check than the screen it mirrors.**
- **A key added to the English file only.**
- **A renamed id.** The end-to-end tests then cannot find the element.
- **A success message shown after a failure.**
- **Testing by rebuilding and clicking only.** Rebuild the jar (`skills/build-and-run/SKILL.md`, rule 4) and run the view's end-to-end tests.
