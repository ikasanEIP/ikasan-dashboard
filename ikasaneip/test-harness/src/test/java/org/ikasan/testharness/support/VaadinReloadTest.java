package org.ikasan.testharness.support;

import com.microsoft.playwright.PlaywrightException;
import com.microsoft.playwright.TimeoutError;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Vaadin#gotoRoute's loading: a page that is not ready in time is loaded once more before the navigation fails. */
class VaadinReloadTest
{
    private final List<String> steps = new ArrayList<>();

    private Runnable step(String name)
    {
        return () -> steps.add(name);
    }

    /** A readiness wait that times out the first n times it is asked. */
    private Runnable readyAfter(int timeouts)
    {
        int[] asked = {0};
        return () -> {
            steps.add("ready?");
            if (asked[0]++ < timeouts)
            {
                throw new TimeoutError("Timeout 30000ms exceeded.\nwaiting for function");
            }
        };
    }

    @Test
    void aReadyPageIsLoadedOnce()
    {
        Vaadin.withOneReload("/scheduler", step("load"), step("reload"), readyAfter(0));
        assertThat(steps).containsExactly("load", "ready?");
    }

    @Test
    void aPageNotReadyInTimeIsLoadedOnceMore()
    {
        Vaadin.withOneReload("/scheduler", step("load"), step("reload"), readyAfter(1));
        assertThat(steps).containsExactly("load", "ready?", "reload", "ready?");
    }

    @Test
    void aLoadThatTimesOutIsTriedOnceMore()
    {
        Runnable slowLoad = () -> {
            steps.add("load");
            throw new TimeoutError("Timeout 30000ms exceeded.");
        };
        Vaadin.withOneReload("/scheduler", slowLoad, step("reload"), readyAfter(0));
        assertThat(steps).containsExactly("load", "reload", "ready?");
    }

    @Test
    void aSecondTimeOutFailsWithTheFirstAttached()
    {
        assertThatThrownBy(() -> Vaadin.withOneReload("/scheduler", step("load"), step("reload"), readyAfter(2)))
            .isInstanceOf(TimeoutError.class)
            .satisfies(e -> assertThat(e.getSuppressed()).hasSize(1).allMatch(TimeoutError.class::isInstance));
        assertThat(steps).as("loaded twice, never a third time").containsExactly("load", "ready?", "reload", "ready?");
    }

    @Test
    void anotherFailureIsNotRetried()
    {
        Runnable broken = () -> {
            steps.add("load");
            throw new PlaywrightException("net::ERR_CONNECTION_REFUSED");
        };
        assertThatThrownBy(() -> Vaadin.withOneReload("/scheduler", broken, step("reload"), readyAfter(0)))
            .isInstanceOf(PlaywrightException.class).hasMessageContaining("ERR_CONNECTION_REFUSED");
        assertThat(steps).containsExactly("load");
    }
}
