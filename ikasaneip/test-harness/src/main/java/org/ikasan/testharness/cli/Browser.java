package org.ikasan.testharness.cli;

import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.impl.driver.Driver;
import org.ikasan.testharness.config.HarnessConfig;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The browser the tests drive ({@code run.browser}), on the machine that runs them. Nothing is needed on the
 * dashboard's host.
 *
 * <p>Playwright downloads the browser on first use into a folder per user ({@code ~/.cache/ms-playwright} on Linux,
 * {@code ~/Library/Caches/ms-playwright} on macOS, {@code %LOCALAPPDATA%\ms-playwright} on Windows), or uses the
 * folder {@code PLAYWRIGHT_BROWSERS_PATH} names. On Windows and macOS the browser needs nothing else; on Linux it needs
 * system libraries, which Playwright can install on Debian and Ubuntu ({@code install-deps}, as root) and which on
 * other distributions come from their own packages.
 */
final class Browser
{
    private Browser()
    {
    }

    /** That the browser is here (downloading it if it is not, as a run would) and starts. */
    static void check(HarnessConfig config, List<String> problems)
    {
        String name = config.run().browser();
        System.out.println("[harness] the browser: " + name + " (Playwright downloads it on first use, unless "
            + "PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD is set)");
        try (Playwright playwright = Playwright.create())
        {
            try (var browser = type(playwright, name).launch(new BrowserType.LaunchOptions().setHeadless(true)))
            {
                System.out.println("[harness] it starts: " + name + " " + browser.version());
            }
        }
        catch (RuntimeException e)
        {
            String problem = "the browser does not start on this machine: " + hint(String.valueOf(e.getMessage()), name)
                + "\n    " + firstLines(String.valueOf(e.getMessage()), 25).replace("\n", "\n    ");
            System.out.println("[harness] PROBLEM  " + problem);
            problems.add(problem);
        }
    }

    /** What to do about a browser that does not start, from Playwright's message. */
    static String hint(String message, String name)
    {
        if (message.contains("missing dependencies") || message.contains("error while loading shared libraries"))
        {
            return "Linux libraries it needs are missing (listed below). Install them as root: on Debian or Ubuntu "
                + "with  mvn exec:java -Dexec.args=\"browser install-deps\"  run as root, elsewhere with the "
                + "distribution's packages";
        }
        if (message.contains("Executable doesn't exist") || message.contains("Looks like Playwright"))
        {
            return name + " is not downloaded. With internet: mvn exec:java -Dexec.args=\"browser install\". Without: "
                + "copy Playwright's browser folder from a machine that has it and set PLAYWRIGHT_BROWSERS_PATH to it, "
                + "with PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD=1";
        }
        if (message.toLowerCase().contains("download"))
        {
            return "the download failed. Without internet, copy Playwright's browser folder from a machine that has "
                + "it, set PLAYWRIGHT_BROWSERS_PATH to it and PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD=1. Behind a proxy, set "
                + "HTTPS_PROXY";
        }
        return "see Playwright's message below";
    }

    /**
     * {@code browser install} downloads the browser now; {@code browser install-deps} installs the Linux libraries it
     * needs (Debian and Ubuntu, as root). Playwright's own command line, without Node.js.
     */
    static void run(HarnessConfig config, List<String> args)
    {
        if (args.isEmpty() || !List.of("install", "install-deps").contains(args.get(0)))
        {
            throw new IllegalArgumentException("usage: browser install | install-deps");
        }
        List<String> command = new ArrayList<>(args.subList(0, 1));
        command.add(config.run().browser());
        ProcessBuilder builder = Driver.ensureDriverInstalled(Map.of(), false).createProcessBuilder();
        builder.command().addAll(command);
        builder.inheritIO();
        int exit;
        try
        {
            exit = builder.start().waitFor();
        }
        catch (java.io.IOException e)
        {
            throw new IllegalStateException("cannot run Playwright: " + e.getMessage(), e);
        }
        catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
        if (exit != 0)
        {
            throw new IllegalStateException("playwright " + String.join(" ", command) + " failed (exit code " + exit + ")");
        }
    }

    private static BrowserType type(Playwright playwright, String name)
    {
        return switch (name)
        {
            case "firefox" -> playwright.firefox();
            case "webkit" -> playwright.webkit();
            default -> playwright.chromium();
        };
    }

    /**
     * Playwright's message without its frame, its stack, and its advice to run Playwright through Node.js or another
     * main class (neither works here: {@code browser install} is the way). What is left names the missing file or
     * the missing Linux libraries.
     */
    static String firstLines(String text, int count)
    {
        List<String> lines = new ArrayList<>();
        for (String line : text.lines().toList())
        {
            if (line.contains("stack='") || lines.size() == count)
            {
                break;
            }
            String clean = line.replaceAll("^[\\s║]+|[\\s║]+$", "");
            if (clean.isEmpty() || clean.matches("[╔╚═╗╝<3 ].*[═╗╝]?") && !clean.matches(".*[A-Za-z]{4}.*")
                || clean.contains("npx ") || clean.contains("exec.mainClass") || clean.startsWith("Error {")
                || clean.contains("Playwright Team"))
            {
                continue;
            }
            lines.add(clean.replaceFirst("^message='", ""));
        }
        return String.join("\n", lines);
    }
}
