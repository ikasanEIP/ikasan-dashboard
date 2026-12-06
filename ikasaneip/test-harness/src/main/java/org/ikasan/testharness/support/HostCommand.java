package org.ikasan.testharness.support;

import com.jcraft.jsch.ChannelExec;
import com.jcraft.jsch.JSch;
import com.jcraft.jsch.JSchException;
import com.jcraft.jsch.Session;
import com.jcraft.jsch.UIKeyboardInteractive;
import com.jcraft.jsch.UserInfo;
import org.ikasan.testharness.config.Encryption;
import org.ikasan.testharness.config.HarnessConfig;

import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Runs a stop, start or status command on the host of an installed dashboard: over ssh when {@code ssh.host} is set,
 * otherwise in this machine's shell ({@code sh -c}, or {@code cmd /s /c} on Windows).
 *
 * <p>ssh is spoken by the harness itself (JSch), so no ssh client is needed and nothing is ever asked: the user logs
 * in with {@code ssh.identityFile} or {@code ssh.password} (which may be {@code ENC(...)}, decrypted when the
 * configuration is loaded), and the host's key must already be in {@code ssh.knownHosts}. The password is never
 * written anywhere, nor put on a command line.
 */
public final class HostCommand
{
    /** A command that has been started, here or on the host. */
    public interface Running
    {
        boolean isAlive();

        /** The exit code, once it has ended (-1 when ssh reported none). */
        int exitValue();

        void destroy();
    }

    /** What a command printed (output and errors together), and its exit code. */
    public record Result(int exitCode, String output) {}

    private static final int CONNECT_MILLIS = 20_000;

    private HostCommand()
    {
    }

    /** Start the command on the host; what it prints is appended to {@code log}, after a line naming it. */
    public static Running start(HarnessConfig config, String command, Path log)
    {
        OutputStream out = open(log, command + (config.ssh().enabled() ? "   (ssh " + config.ssh().destination() + ")" : ""));
        if (config.ssh().enabled())
        {
            return ssh(config.ssh(), command, out);
        }
        return local(shell(command), out);
    }

    /** Start a program with its arguments on this machine, without a shell (dashboard.restartCommand). */
    public static Running startHere(List<String> command, Path log)
    {
        return local(command, open(log, command.toString()));
    }

    /** Run the command on the host to its end, or until the timeout, and return what it printed. */
    public static Result run(HarnessConfig config, String command, Duration timeout)
    {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        return waitFor(config.ssh().enabled() ? ssh(config.ssh(), command, out) : local(shell(command), out), out,
            command, timeout);
    }

    /** Run the command in this machine's shell to its end, or until the timeout, and return what it printed. */
    static Result runHere(String command, Duration timeout)
    {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        return waitFor(local(shell(command), out), out, command, timeout);
    }

    /**
     * This machine's shell, running the command as one line: {@code sh -c} on Linux and macOS, {@code cmd /s /c} on
     * Windows. On Windows the line is put in quotes, which {@code /s} takes off again, so that quotes inside it (a
     * path with spaces, say) reach cmd as they were written.
     */
    static List<String> shell(String command)
    {
        return windows() ? List.of("cmd", "/s", "/c", "\"" + command + "\"") : List.of("sh", "-c", command);
    }

    static boolean windows()
    {
        return System.getProperty("os.name", "").startsWith("Windows");
    }

    private static Result waitFor(Running running, ByteArrayOutputStream out, String command, Duration timeout)
    {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (running.isAlive())
        {
            if (System.nanoTime() > deadline)
            {
                running.destroy();
                throw new IllegalStateException("'" + command + "' did not end within " + timeout.toSeconds() + "s");
            }
            pause(100);
        }
        return new Result(running.exitValue(), out.toString(StandardCharsets.UTF_8));
    }

    // ---------------------------------------------------------------------------------------------------- local

    private static Running local(List<String> command, OutputStream out)
    {
        Process process;
        try
        {
            process = new ProcessBuilder(command).redirectErrorStream(true).start();
        }
        catch (IOException e)
        {
            close(out);
            throw new IllegalStateException("cannot run the command " + command + ": " + e.getMessage(), e);
        }
        Thread copy = Thread.ofVirtual().start(() -> {
            try (var in = process.getInputStream())
            {
                in.transferTo(out);
            }
            catch (IOException ignored)
            {
                // the process went away
            }
            finally
            {
                close(out);
            }
        });
        return new Running()
        {
            @Override
            public boolean isAlive()
            {
                if (process.isAlive())
                {
                    return true;
                }
                join(copy);
                return false;
            }

            @Override
            public int exitValue()
            {
                join(copy);
                return process.exitValue();
            }

            @Override
            public void destroy()
            {
                process.destroy();
            }
        };
    }

    private static void join(Thread thread)
    {
        try
        {
            thread.join(Duration.ofSeconds(5));
        }
        catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
        }
    }

    // ------------------------------------------------------------------------------------------------------ ssh

    private static Running ssh(HarnessConfig.Ssh ssh, String command, OutputStream out)
    {
        Session session = null;
        try
        {
            session = session(ssh);
            ChannelExec channel = (ChannelExec) session.openChannel("exec");
            channel.setCommand(command);
            channel.setInputStream(null);
            channel.setOutputStream(out, true);
            channel.setErrStream(out, true);
            channel.connect(CONNECT_MILLIS);
            Session connected = session;
            return new Running()
            {
                @Override
                public boolean isAlive()
                {
                    if (!channel.isClosed())
                    {
                        return true;
                    }
                    end();
                    return false;
                }

                @Override
                public int exitValue()
                {
                    return channel.getExitStatus();
                }

                @Override
                public void destroy()
                {
                    end();
                }

                private void end()
                {
                    channel.disconnect();
                    connected.disconnect();
                    close(out);
                }
            };
        }
        catch (JSchException e)
        {
            if (session != null)
            {
                session.disconnect();
            }
            close(out);
            throw new IllegalStateException("ssh to " + ssh.destination() + ": " + explain(e, ssh), e);
        }
    }

    /** A logged-in ssh session: the host's key checked against known_hosts, then the key or the password. */
    static Session session(HarnessConfig.Ssh ssh) throws JSchException
    {
        Path knownHosts = Encryption.path(ssh.knownHosts() == null || ssh.knownHosts().isBlank()
            ? "~/.ssh/known_hosts" : ssh.knownHosts());
        if (!Files.isRegularFile(knownHosts))
        {
            throw new IllegalStateException("ssh to " + ssh.destination() + ": the known_hosts file " + knownHosts
                + " does not exist. Log in once by hand from this machine (ssh " + ssh.destination()
                + ") to record the host's key, or set ssh.knownHosts");
        }
        JSch jsch = new JSch();
        jsch.setKnownHosts(knownHosts.toString());
        if (ssh.identityFile() != null && !ssh.identityFile().isBlank())
        {
            jsch.addIdentity(Encryption.path(ssh.identityFile()).toString());
        }
        Session session = jsch.getSession(ssh.user(), ssh.host(), ssh.port() > 0 ? ssh.port() : 22);
        session.setDaemonThread(true);
        // never accept a host whose key is not known, or has changed
        session.setConfig("StrictHostKeyChecking", "yes");
        if (ssh.password() != null && !ssh.password().isEmpty())
        {
            session.setPassword(ssh.password());
            session.setUserInfo(new PasswordOnly(ssh.password()));
        }
        session.connect(CONNECT_MILLIS);
        return session;
    }

    /** What went wrong, in words, with what to do: never the password. */
    static String explain(JSchException e, HarnessConfig.Ssh ssh)
    {
        String message = String.valueOf(e.getMessage());
        if (message.startsWith("Auth fail") || message.startsWith("Auth cancel")
            || message.contains("Too many authentication failures"))
        {
            return "the login was refused: " + (ssh.password() != null && !ssh.password().isEmpty()
                ? "the password is wrong, or the host does not allow password logins"
                : "the key in ssh.identityFile is not in " + ssh.user() + "'s authorized_keys") + " (" + message + ")";
        }
        if (message.startsWith("UnknownHostKey") || message.startsWith("reject HostKey"))
        {
            return "the host's key is not in known_hosts: log in once by hand from this machine to record it ("
                + message + ")";
        }
        if (message.startsWith("HostKey has been changed"))
        {
            return "the host's key is not the one recorded in known_hosts: it was reinstalled, or this is another "
                + "host. Check with whoever runs it before you remove the old key (" + message + ")";
        }
        if (e.getCause() != null)
        {
            return message + " (" + e.getCause().getMessage() + ")";
        }
        return message;
    }

    /**
     * Answers a password or keyboard-interactive prompt with the password, once each: a wrong password is not offered
     * again until the server gives up. Says no to anything else (an unknown host key is never accepted).
     */
    private static final class PasswordOnly implements UserInfo, UIKeyboardInteractive
    {
        private final String password;
        private boolean passwordGiven;
        private boolean keyboardGiven;

        PasswordOnly(String password)
        {
            this.password = password;
        }

        @Override
        public String getPassphrase()
        {
            return null;
        }

        @Override
        public String getPassword()
        {
            return password;
        }

        @Override
        public boolean promptPassword(String message)
        {
            boolean first = !passwordGiven;
            passwordGiven = true;
            return first;
        }

        @Override
        public boolean promptPassphrase(String message)
        {
            return false;
        }

        @Override
        public boolean promptYesNo(String message)
        {
            return false;
        }

        @Override
        public void showMessage(String message)
        {
        }

        @Override
        public String[] promptKeyboardInteractive(String destination, String name, String instruction, String[] prompt,
                                                  boolean[] echo)
        {
            if (keyboardGiven)
            {
                return null;
            }
            keyboardGiven = true;
            String[] answers = new String[prompt.length];
            for (int i = 0; i < prompt.length; i++)
            {
                answers[i] = echo[i] ? "" : password;
            }
            return answers;
        }
    }

    // ---------------------------------------------------------------------------------------------------- output

    private static OutputStream open(Path log, String what)
    {
        try
        {
            Files.createDirectories(log.toAbsolutePath().getParent());
            Files.writeString(log, "--- " + Instant.now() + " " + what + "\n", StandardOpenOption.CREATE,
                StandardOpenOption.APPEND);
            return new FileOutputStream(log.toFile(), true);
        }
        catch (IOException e)
        {
            throw new IllegalStateException("cannot write " + log + ": " + e.getMessage(), e);
        }
    }

    private static void close(OutputStream out)
    {
        try
        {
            out.close();
        }
        catch (IOException ignored)
        {
            // nothing more to write
        }
    }

    private static void pause(long millis)
    {
        try
        {
            Thread.sleep(millis);
        }
        catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
