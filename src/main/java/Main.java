import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

public class Main {
    private static final Set<String> BUILTINS =
            Set.of("echo", "type", "pwd", "exit", "cd", "jobs");

    private PrintStream originalOut;
    private PrintStream originalErr;
    private final List<JobInfo> backgroundJobs = new ArrayList<>();

    public Main() {
        this.originalOut = System.out;
        this.originalErr = System.err;
    }

    public static void main(String[] args) throws IOException {
        Main shell = new Main();
        shell.run();
    }

    private void run() throws IOException {
        BufferedReader reader = new BufferedReader(new InputStreamReader(System.in));
        String line;

        while (true) {
            reapBackgroundJobs(true, System.out);
            System.out.print("$ ");
            System.out.flush();
            line = reader.readLine();
            if (line == null) {
                break;
            }
            line = line.trim();
            if (line.isEmpty()) {
                continue;
            }

            try {
                executeCommand(line);
            } catch (Exception e) {
                originalErr.println("Error: " + e.getMessage());
            }
        }
    }

    static class ParsedSegment {
        String[] parts;
        String redirectFile;
        boolean isAppend;
        int redirectStream;
    }

    private void executeCommand(String command) throws IOException {
        List<String> segments = splitPipeline(command);
        if (segments.isEmpty()) {
            return;
        }

        if (segments.size() == 1) {
            executeSingleCommand(segments.get(0));
        } else {
            executePipelineCommand(segments);
        }
    }

    private void executeSingleCommand(String command) throws IOException {
        RedirectionInfo redirectInfo = parseRedirection(command);
        String actualCommand = redirectInfo.command;
        String redirectFile = redirectInfo.file;
        boolean isAppend = redirectInfo.isAppend;
        int redirectStream = redirectInfo.redirectStream;

        List<String> argsList = parseArguments(actualCommand);
        if (argsList.isEmpty()) {
            return;
        }

        boolean isBackground = false;
        if (argsList.get(argsList.size() - 1).equals("&")) {
            isBackground = true;
            argsList.remove(argsList.size() - 1);
        }

        if (argsList.isEmpty()) {
            return;
        }
        String[] parts = argsList.toArray(new String[0]);

        // Handle built-in commands
        if (parts[0].equals("echo")) {
            executeBuiltinWithRedirection(parts, redirectFile, isAppend, redirectStream, () -> handleEcho(parts, System.out));
            return;
        }
        if (parts[0].equals("type")) {
            executeBuiltinWithRedirection(parts, redirectFile, isAppend, redirectStream, () -> handleType(parts, System.out));
            return;
        }
        if (parts[0].equals("exit")) {
            System.exit(parts.length > 1 ? Integer.parseInt(parts[1]) : 0);
        }
        if (parts[0].equals("pwd")) {
            executeBuiltinWithRedirection(parts, redirectFile, isAppend, redirectStream, () -> System.out.println(System.getProperty("user.dir")));
            return;
        }
        if (parts[0].equals("jobs")) {
            executeBuiltinWithRedirection(parts, redirectFile, isAppend, redirectStream, () -> handleJobs(System.out));
            return;
        }
        if (parts[0].equals("cd")) {
            executeBuiltinWithRedirection(parts, redirectFile, isAppend, redirectStream, () -> handleCd(parts, System.out, System.err));
            return;
        }

        // External command
        ParsedSegment seg = new ParsedSegment();
        seg.parts = parts;
        seg.redirectFile = redirectFile;
        seg.isAppend = isAppend;
        seg.redirectStream = redirectStream;

        try {
            executePipeline(List.of(seg), isBackground);
        } catch (IOException e) {
            System.err.println(parts[0] + ": command not found");
        }
    }

    private void executeBuiltinWithRedirection(String[] parts, String redirectFile, boolean isAppend, int redirectStream, Runnable action) {
        PrintStream redirectedStream = null;
        FileOutputStream fos = null;

        if (redirectFile != null) {
            try {
                File file = new File(redirectFile);
                File parent = file.getParentFile();
                if (parent != null) {
                    parent.mkdirs();
                }
                fos = new FileOutputStream(file, isAppend);
                redirectedStream = new PrintStream(fos);
                if (redirectStream == 1) {
                    System.setOut(redirectedStream);
                } else if (redirectStream == 2) {
                    System.setErr(redirectedStream);
                }
            } catch (IOException e) {
                System.setOut(originalOut);
                System.setErr(originalErr);
                originalErr.println("Error opening file for redirection: " + e.getMessage());
                return;
            }
        }

        try {
            action.run();
        } finally {
            System.setOut(originalOut);
            System.setErr(originalErr);
            if (fos != null) {
                redirectedStream.flush();
                try {
                    redirectedStream.close();
                } catch (Exception ignored) {}
            }
        }
    }

    private void handleCd(String[] parts, PrintStream out, PrintStream err) {
        if (parts.length < 2) {
            out.println("cd: missing argument");
            return;
        }
        try {
            String targetPath = parts[1];
            if (targetPath.equals("~")) {
                targetPath = System.getenv("HOME");
                if (targetPath == null) {
                    targetPath = System.getProperty("user.home");
                }
            } else if (targetPath.startsWith("~/")) {
                String home = System.getenv("HOME");
                if (home == null) {
                    home = System.getProperty("user.home");
                }
                targetPath = home + targetPath.substring(1);
            }
            File dir = new File(targetPath);
            if (!dir.isAbsolute()) {
                dir = new File(System.getProperty("user.dir"), targetPath);
            }
            if (dir.exists() && dir.isDirectory()) {
                System.setProperty("user.dir", dir.getAbsoluteFile().toPath().normalize().toString());
            } else {
                err.println("cd: " + parts[1] + ": No such file or directory");
            }
        } catch (Exception e) {
            err.println("cd: " + e.getMessage());
        }
    }

    private RedirectionInfo parseRedirection(String command) {
        int length = command.length();
        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;
        boolean escaped = false;

        for (int i = 0; i < length; i++) {
            char c = command.charAt(i);

            if (escaped) {
                escaped = false;
                continue;
            }

            if (inSingleQuotes) {
                if (c == '\'') {
                    inSingleQuotes = false;
                }
                continue;
            }

            if (inDoubleQuotes) {
                if (c == '\\') {
                    escaped = true;
                } else if (c == '"') {
                    inDoubleQuotes = false;
                }
                continue;
            }

            if (c == '\\') {
                escaped = true;
                continue;
            }
            if (c == '\'') {
                inSingleQuotes = true;
                continue;
            }
            if (c == '"') {
                inDoubleQuotes = true;
                continue;
            }

            if (command.startsWith("2>>", i)) {
                String cmdPart = command.substring(0, i).trim();
                String filePart = command.substring(i + 3).trim();
                filePart = stripQuotes(filePart);
                return new RedirectionInfo(cmdPart, filePart, true, 2);
            }
            if (command.startsWith("1>>", i)) {
                String cmdPart = command.substring(0, i).trim();
                String filePart = command.substring(i + 3).trim();
                filePart = stripQuotes(filePart);
                return new RedirectionInfo(cmdPart, filePart, true, 1);
            }
            if (command.startsWith(">>", i)) {
                String cmdPart = command.substring(0, i).trim();
                String filePart = command.substring(i + 2).trim();
                filePart = stripQuotes(filePart);
                return new RedirectionInfo(cmdPart, filePart, true, 1);
            }
            if (command.startsWith("2>", i)) {
                String cmdPart = command.substring(0, i).trim();
                String filePart = command.substring(i + 2).trim();
                filePart = stripQuotes(filePart);
                return new RedirectionInfo(cmdPart, filePart, false, 2);
            }
            if (command.startsWith("1>", i)) {
                String cmdPart = command.substring(0, i).trim();
                String filePart = command.substring(i + 2).trim();
                filePart = stripQuotes(filePart);
                return new RedirectionInfo(cmdPart, filePart, false, 1);
            }
            if (command.startsWith(">", i)) {
                String cmdPart = command.substring(0, i).trim();
                String filePart = command.substring(i + 1).trim();
                filePart = stripQuotes(filePart);
                return new RedirectionInfo(cmdPart, filePart, false, 1);
            }
        }

        return new RedirectionInfo(command, null, false, 1);
    }

    private List<String> splitPipeline(String command) {
        List<String> segments = new ArrayList<>();
        StringBuilder currentSegment = new StringBuilder();
        int length = command.length();
        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;
        boolean escaped = false;

        for (int i = 0; i < length; i++) {
            char c = command.charAt(i);

            if (escaped) {
                currentSegment.append(c);
                escaped = false;
                continue;
            }

            if (inSingleQuotes) {
                if (c == '\'') {
                    inSingleQuotes = false;
                }
                currentSegment.append(c);
                continue;
            }

            if (inDoubleQuotes) {
                if (c == '\\') {
                    escaped = true;
                } else if (c == '"') {
                    inDoubleQuotes = false;
                }
                currentSegment.append(c);
                continue;
            }

            if (c == '\\') {
                escaped = true;
                currentSegment.append(c);
                continue;
            }
            if (c == '\'') {
                inSingleQuotes = true;
                currentSegment.append(c);
                continue;
            }
            if (c == '"') {
                inDoubleQuotes = true;
                currentSegment.append(c);
                continue;
            }

            if (c == '|') {
                segments.add(currentSegment.toString());
                currentSegment.setLength(0);
            } else {
                currentSegment.append(c);
            }
        }
        segments.add(currentSegment.toString());
        return segments;
    }

    private void executePipelineCommand(List<String> segments) throws IOException {
        List<ParsedSegment> parsedSegments = new ArrayList<>();
        boolean isBackground = false;

        for (int i = 0; i < segments.size(); i++) {
            String segStr = segments.get(i);
            RedirectionInfo redirectInfo = parseRedirection(segStr);
            List<String> argsList = parseArguments(redirectInfo.command);
            if (argsList.isEmpty()) {
                continue;
            }

            if (i == segments.size() - 1) {
                if (argsList.get(argsList.size() - 1).equals("&")) {
                    isBackground = true;
                    argsList.remove(argsList.size() - 1);
                }
            }

            if (argsList.isEmpty()) {
                continue;
            }

            ParsedSegment parsed = new ParsedSegment();
            parsed.parts = argsList.toArray(new String[0]);
            parsed.redirectFile = redirectInfo.file;
            parsed.isAppend = redirectInfo.isAppend;
            parsed.redirectStream = redirectInfo.redirectStream;
            parsedSegments.add(parsed);
        }

        if (parsedSegments.isEmpty()) {
            return;
        }

        executePipeline(parsedSegments, isBackground);
    }

    private boolean isBuiltin(String commandName) {
        return BUILTINS.contains(commandName);
    }

    private void handleEcho(String[] parts, PrintStream out) {
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i < parts.length; i++) {
            if (i > 1) sb.append(" ");
            sb.append(parts[i]);
        }
        out.println(sb.toString());
    }

    private void handleJobs(PrintStream out) {
        reapBackgroundJobs(false, out);
    }

    private void reapBackgroundJobs(boolean printOnlyDone, PrintStream out) {
        List<JobInfo> toRemove = new ArrayList<>();
        int size = backgroundJobs.size();

        for (int i = 0; i < size; i++) {
            JobInfo job = backgroundJobs.get(i);
            String marker = " ";
            if (i == size - 1) {
                marker = "+";
            } else if (i == size - 2) {
                marker = "-";
            }

            boolean isAlive = false;
            if (job.process != null) {
                isAlive = job.process.isAlive();
            } else if (job.thread != null) {
                isAlive = job.thread.isAlive();
            }

            if (isAlive) {
                if (!printOnlyDone) {
                    String statusField = String.format("%-24s", "Running");
                    out.println("[" + job.jobNumber + "]" + marker + "  " + statusField + job.command + " &");
                }
            } else {
                String statusField = String.format("%-24s", "Done");
                out.println("[" + job.jobNumber + "]" + marker + "  " + statusField + job.command);
                toRemove.add(job);
            }
        }

        backgroundJobs.removeAll(toRemove);
    }

    private void handleType(String[] parts, PrintStream out) {
        if (parts.length < 2) {
            out.println("type: missing argument");
            return;
        }

        String target = parts[1];

        if (BUILTINS.contains(target)) {
            out.println(target + " is a shell builtin");
            return;
        }

        String executablePath = findExecutable(target);
        if (executablePath != null) {
            out.println(target + " is " + executablePath);
            return;
        }

        out.println(target + ": not found");
    }

    private void runBuiltinCommand(String[] parts, PrintStream out, PrintStream err) {
        if (parts[0].equals("echo")) {
            handleEcho(parts, out);
        } else if (parts[0].equals("type")) {
            handleType(parts, out);
        } else if (parts[0].equals("pwd")) {
            out.println(System.getProperty("user.dir"));
        } else if (parts[0].equals("jobs")) {
            handleJobs(out);
        } else if (parts[0].equals("cd")) {
            handleCd(parts, out, err);
        }
    }

    private String findExecutable(String command) {
        String pathEnvironment = System.getenv("PATH");
        if (pathEnvironment == null) {
            return null;
        }

        String[] extensions = System.getProperty("os.name").toLowerCase().contains("win")
                ? new String[]{"", ".exe", ".bat", ".cmd"}
                : new String[]{""};

        for (String directory : pathEnvironment.split(File.pathSeparator)) {
            for (String ext : extensions) {
                Path path = Paths.get(directory, command + ext);
                if (Files.exists(path) && Files.isExecutable(path)) {
                    return path.toString();
                }
            }
        }

        return null;
    }

    private boolean checkCommandExists(String cmd) {
        if (findExecutable(cmd) != null) {
            return true;
        }
        File file = new File(cmd);
        return file.exists();
    }

    private void transferWithFlush(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[4096];
        int read;
        while ((read = in.read(buffer)) != -1) {
            out.write(buffer, 0, read);
            out.flush();
        }
    }

    private void executePipeline(List<ParsedSegment> segments, boolean isBackground) throws IOException {
        int n = segments.size();

        // 1. Verify existence of all external commands in the pipeline
        for (ParsedSegment seg : segments) {
            if (!isBuiltin(seg.parts[0])) {
                if (!checkCommandExists(seg.parts[0])) {
                    throw new IOException(seg.parts[0] + ": command not found");
                }
            }
        }

        // 2. Prepare streams for each segment
        OutputStream[] outStreams = new OutputStream[n];
        InputStream[] inStreams = new InputStream[n];

        List<PipedOutputStream> pipedOutputStreams = new ArrayList<>();
        List<PipedInputStream> pipedInputStreams = new ArrayList<>();

        for (int i = 0; i < n; i++) {
            ParsedSegment seg = segments.get(i);

            if (i == 0) {
                inStreams[i] = System.in;
            } else {
                inStreams[i] = pipedInputStreams.get(i - 1);
            }

            if (i == n - 1) {
                if (seg.redirectFile != null && seg.redirectStream == 1) {
                    File file = new File(seg.redirectFile);
                    File parent = file.getParentFile();
                    if (parent != null) {
                        parent.mkdirs();
                    }
                    outStreams[i] = new FileOutputStream(file, seg.isAppend);
                } else {
                    outStreams[i] = System.out;
                }
            } else {
                PipedOutputStream pos = new PipedOutputStream();
                PipedInputStream pis = new PipedInputStream(pos);
                pipedOutputStreams.add(pos);
                pipedInputStreams.add(pis);
                outStreams[i] = pos;
            }
        }

        // 3. Start execution of all segments
        Thread[] builtinThreads = new Thread[n];
        Process[] externalProcesses = new Process[n];

        Process lastProcess = null;
        Thread lastThread = null;

        for (int i = 0; i < n; i++) {
            ParsedSegment seg = segments.get(i);
            final int index = i;

            if (isBuiltin(seg.parts[0])) {
                Thread t = new Thread(() -> {
                    PrintStream out = (outStreams[index] == System.out) ? System.out : new PrintStream(outStreams[index]);
                    try {
                        PrintStream err = System.err;
                        FileOutputStream errFos = null;
                        if (seg.redirectFile != null && seg.redirectStream == 2) {
                            File file = new File(seg.redirectFile);
                            File parent = file.getParentFile();
                            if (parent != null) {
                                parent.mkdirs();
                            }
                            errFos = new FileOutputStream(file, seg.isAppend);
                            err = new PrintStream(errFos);
                        }

                        runBuiltinCommand(seg.parts, out, err);

                        if (errFos != null) {
                            err.flush();
                            errFos.close();
                        }
                    } catch (IOException ignored) {
                    } finally {
                        if (outStreams[index] != System.out) {
                            out.flush();
                            out.close();
                        }
                    }
                });
                builtinThreads[i] = t;
                if (i == n - 1) {
                    lastThread = t;
                }

                if (i > 0) {
                    Thread drainThread = new Thread(() -> {
                        try (InputStream in = inStreams[index]) {
                            in.transferTo(OutputStream.nullOutputStream());
                        } catch (IOException ignored) {}
                    });
                    drainThread.start();
                }

                t.start();
            } else {
                ProcessBuilder pb = new ProcessBuilder(seg.parts);
                pb.directory(new File(System.getProperty("user.dir")));

                if (seg.redirectFile != null && seg.redirectStream == 2) {
                    File file = new File(seg.redirectFile);
                    File parent = file.getParentFile();
                    if (parent != null) {
                        parent.mkdirs();
                    }
                    if (seg.isAppend) {
                        pb.redirectError(ProcessBuilder.Redirect.appendTo(file));
                    } else {
                        pb.redirectError(ProcessBuilder.Redirect.to(file));
                    }
                } else {
                    pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                }

                if (i == 0) {
                    pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
                } else {
                    pb.redirectInput(ProcessBuilder.Redirect.PIPE);
                }

                if (i == n - 1) {
                    if (seg.redirectFile != null && seg.redirectStream == 1) {
                        File file = new File(seg.redirectFile);
                        File parent = file.getParentFile();
                        if (parent != null) {
                            parent.mkdirs();
                        }
                        if (seg.isAppend) {
                            pb.redirectOutput(ProcessBuilder.Redirect.appendTo(file));
                        } else {
                            pb.redirectOutput(ProcessBuilder.Redirect.to(file));
                        }
                    } else {
                        pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                    }
                } else {
                    pb.redirectOutput(ProcessBuilder.Redirect.PIPE);
                }

                Process p = pb.start();
                externalProcesses[i] = p;
                if (i == n - 1) {
                    lastProcess = p;
                }

                if (i > 0) {
                    Thread pipeThread = new Thread(() -> {
                        try (InputStream in = inStreams[index];
                             OutputStream out = p.getOutputStream()) {
                            transferWithFlush(in, out);
                        } catch (IOException ignored) {}
                    });
                    pipeThread.start();
                }

                if (i < n - 1) {
                    Thread pipeThread = new Thread(() -> {
                        try (InputStream in = p.getInputStream();
                             OutputStream out = outStreams[index]) {
                            transferWithFlush(in, out);
                        } catch (IOException ignored) {}
                    });
                    pipeThread.start();
                }
            }
        }

        // 4. Handle foreground / background wait logic
        if (isBackground) {
            long pid = 0;
            if (lastProcess != null) {
                pid = lastProcess.pid();
            } else {
                pid = ProcessHandle.current().pid();
            }

            int jobNum;
            if (backgroundJobs.isEmpty()) {
                jobNum = 1;
            } else {
                int maxJobNum = 0;
                for (JobInfo job : backgroundJobs) {
                    if (job.jobNumber > maxJobNum) {
                        maxJobNum = job.jobNumber;
                    }
                }
                jobNum = maxJobNum + 1;
            }
            System.out.println("[" + jobNum + "] " + pid);

            List<String> cmdParts = new ArrayList<>();
            for (ParsedSegment seg : segments) {
                cmdParts.add(String.join(" ", seg.parts));
            }
            String commandLine = String.join(" | ", cmdParts);

            backgroundJobs.add(new JobInfo(jobNum, pid, lastProcess, lastThread, commandLine));
        } else {
            for (int i = 0; i < n; i++) {
                if (externalProcesses[i] != null) {
                    try {
                        externalProcesses[i].waitFor();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
                if (builtinThreads[i] != null) {
                    try {
                        builtinThreads[i].join();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
            }
        }
    }

    private List<String> parseArguments(String command) {
        List<String> tokens = new ArrayList<>();
        StringBuilder currentToken = new StringBuilder();
        int length = command.length();
        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;
        boolean escaped = false;
        boolean tokenActive = false;

        for (int i = 0; i < length; i++) {
            char c = command.charAt(i);

            if (escaped) {
                currentToken.append(c);
                escaped = false;
                tokenActive = true;
                continue;
            }

            if (inSingleQuotes) {
                if (c == '\'') {
                    inSingleQuotes = false;
                } else {
                    currentToken.append(c);
                }
                continue;
            }

            if (inDoubleQuotes) {
                if (c == '\\') {
                    if (i + 1 < length) {
                        char next = command.charAt(i + 1);
                        if (next == '"' || next == '\\' || next == '$' || next == '`') {
                            currentToken.append(next);
                            i++;
                        } else {
                            currentToken.append('\\');
                        }
                    } else {
                        currentToken.append('\\');
                    }
                } else if (c == '"') {
                    inDoubleQuotes = false;
                } else {
                    currentToken.append(c);
                }
                continue;
            }

            if (c == '\\') {
                escaped = true;
                tokenActive = true;
            } else if (c == '\'') {
                inSingleQuotes = true;
                tokenActive = true;
            } else if (c == '"') {
                inDoubleQuotes = true;
                tokenActive = true;
            } else if (Character.isWhitespace(c)) {
                if (tokenActive) {
                    tokens.add(currentToken.toString());
                    currentToken.setLength(0);
                    tokenActive = false;
                }
            } else {
                currentToken.append(c);
                tokenActive = true;
            }
        }

        if (tokenActive) {
            tokens.add(currentToken.toString());
        }

        return tokens;
    }

    private String stripQuotes(String s) {
        List<String> tokens = parseArguments(s);
        return tokens.isEmpty() ? s : tokens.get(0);
    }

    static class RedirectionInfo {
        String command;
        String file;
        boolean isAppend;
        int redirectStream;

        RedirectionInfo(String command, String file, boolean isAppend, int redirectStream) {
            this.command = command;
            this.file = file;
            this.isAppend = isAppend;
            this.redirectStream = redirectStream;
        }
    }

    static class JobInfo {
        int jobNumber;
        long pid;
        Process process;
        Thread thread;
        String command;

        JobInfo(int jobNumber, long pid, Process process, Thread thread, String command) {
            this.jobNumber = jobNumber;
            this.pid = pid;
            this.process = process;
            this.thread = thread;
            this.command = command;
        }
    }
}
