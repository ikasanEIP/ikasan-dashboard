package org.ikasan.testharness.it.auth;

import com.microsoft.playwright.Page;
import org.ikasan.testharness.config.HarnessConfig;
import org.ikasan.testharness.junit.HarnessTest;
import org.ikasan.testharness.junit.Unauthenticated;
import org.ikasan.testharness.pages.LoginPage;
import org.ikasan.testharness.support.Vaadin;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The login page's language: choosing one switches the dashboard to it after login, and it is remembered in the
 * browser (the {@code ikasan-language} cookie), so the next login page offers it again.
 */
@HarnessTest
@Tag("auth")
@Unauthenticated
class LocaleIT
{
    @Test
    @Tag("smoke")
    void chosenLanguageIsUsedAfterLoginAndRemembered(LoginPage login, Page page, HarnessConfig config)
    {
        login.open();
        Vaadin.selectOption(login.languageSelect(), "日本語");
        Vaadin.waitForVaadin(page);

        assertThat(page.context().cookies()).as("cookies")
            .anySatisfy(c -> assertThat(c.name + "=" + c.value).isEqualTo("ikasan-language=ja"));

        // a new login page in the same browser offers the language chosen
        Page second = page.context().newPage();
        new LoginPage(second).open();
        assertThat(new LoginPage(second).languageSelect()).containsText("日本語");
        second.close();

        login.login(config.dashboard().username(), config.dashboard().password());
        Vaadin.waitForVaadin(page);
        assertThat(page.locator("#searchMenuItem")).containsText("検索");
        assertThat(page.locator("#schedulerMenuItem")).containsText("スケジューラ");
    }
}
