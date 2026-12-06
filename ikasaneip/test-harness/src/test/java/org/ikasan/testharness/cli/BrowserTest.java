package org.ikasan.testharness.cli;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** What check tells someone whose browser does not start, from Playwright's message. */
class BrowserTest
{
    @Test
    void missingLinuxLibrariesPointToInstallDeps()
    {
        assertThat(Browser.hint("Host system is missing dependencies to run browsers.\n  sudo apt-get install libnss3", "chromium"))
            .contains("Linux libraries").contains("browser install-deps").contains("distribution's packages");
    }

    @Test
    void aBrowserNotDownloadedPointsToInstallAndTheOfflineWay()
    {
        assertThat(Browser.hint("Executable doesn't exist at /home/x/.cache/ms-playwright/chromium-1187/chrome", "chromium"))
            .contains("browser install").contains("PLAYWRIGHT_BROWSERS_PATH").contains("PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD=1");
    }

    @Test
    void aFailedDownloadPointsToTheOfflineWay()
    {
        assertThat(Browser.hint("Failed to download Chromium 140.0 (playwright build v1187)", "chromium"))
            .contains("PLAYWRIGHT_BROWSERS_PATH").contains("HTTPS_PROXY");
    }

    @Test
    void playwrightsMessageIsShownWithoutItsFrameOrAdviceThatDoesNotApply()
    {
        String message = """
            Error {
              message='Executable doesn't exist at /home/x/ms-playwright/chromium_headless_shell-1187/chrome-linux/headless_shell
            ╔══════════════════════════════════════════════════════════════════╗
            ║ Looks like Playwright was just installed or updated.             ║
            ║ Please run the following command to download new browsers:       ║
            ║                                                                  ║
            ║     mvn exec:java -e -D exec.mainClass=com.microsoft.playwright.CLI -D exec.args="install" ║
            ║                                                                  ║
            ║ <3 Playwright Team                                               ║
            ╚══════════════════════════════════════════════════════════════════╝
              name='Error
              stack='Error: Executable doesn't exist at ...
            """;
        assertThat(Browser.firstLines(message, 25)).startsWith("Executable doesn't exist at /home/x/ms-playwright/")
            .doesNotContain("exec.mainClass").doesNotContain("╔").doesNotContain("Playwright Team").doesNotContain("stack");
    }

    @Test
    void theMissingLinuxLibrariesAreKept()
    {
        String message = """
            ╔══════════════════════════════════════════════════════╗
            ║ Host system is missing dependencies to run browsers. ║
            ║ Please install them with the following command:      ║
            ║                                                      ║
            ║     sudo npx playwright install-deps                 ║
            ║                                                      ║
            ║ Alternatively, use apt:                              ║
            ║     sudo apt-get install libnss3\\                   ║
            ║         libatk1.0-0                                  ║
            ╚══════════════════════════════════════════════════════╝
            """;
        assertThat(Browser.firstLines(message, 25)).contains("missing dependencies").contains("libnss3")
            .contains("libatk1.0-0").doesNotContain("npx");
    }
}
