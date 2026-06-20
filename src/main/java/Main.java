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
            reapBackgroundJobs(true);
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

    private void executeCommand(String command) throws IOException {
        // Parse redirection
        RedirectionInfo redirectInfo = parseRedirection(command);
        String actualCommand = redirectInfo.command;
        String redirectFile = redirectInfo.file;
        boolean isAppend = redirectInfo.isAppend;
        int redirectStream = redirectInfo.redirectStream;

        // Setup output/error redirection if needed
        PrintStream redirectedStream = null;
        FileOutputStream fos = null;

        if (redirectFile != null) {
            try {
                // Create file if it doesn't exist, and open in append or overwrite mode
                File file = new File(redirectFile);
                File parent = file.getParentFile();
                if (parent != null) {
                    parent.mkdirs(); // Create parent directories if needed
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
            executeActualCommand(actualCommand, redirectFile, isAppend, redirectStream);
        } finally {
            // Restore stdout and stderr
            System.setOut(originalOut);
            System.setErr(originalErr);
            if (fos != null) {
                redirectedStream.flush();
                redirectedStream.close();
            }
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

    private void executeActualCommand(String command, String redirectFile, boolean isAppend, int redirectStream) {
        List<String> argsList = parseArguments(command);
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
            handleEcho(parts);
            return;
        }

        if (parts[0].equals("type")) {
            handleType(parts);
            return;
        }

        if (parts[0].equals("exit")) {
            System.exit(parts.length > 1 ? Integer.parseInt(parts[1]) : 0);
        }

        if (parts[0].equals("pwd")) {
            System.out.println(System.getProperty("user.dir"));
            return;
        }

        if (parts[0].equals("jobs")) {
            handleJobs();
            return;
        }

        if (parts[0].equals("cd")) {
            if (parts.length < 2) {
                System.out.println("cd: missing argument");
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
                    System.err.println("cd: " + parts[1] + ": No such file or directory");
                }
            } catch (Exception e) {
                System.err.println("cd: " + e.getMessage());
            }
            return;
        }

        // Try to execute as external command
        try {
            executeExternalCommand(parts, redirectFile, isAppend, redirectStream, isBackground);
        } catch (IOException e) {
            System.err.println(parts[0] + ": command not found");
        }
    }

    private void handleEcho(String[] parts) {
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i < parts.length; i++) {
            if (i > 1) sb.append(" ");
            sb.append(parts[i]);
        }
        System.out.println(sb.toString());
    }

    private void handleJobs() {
        reapBackgroundJobs(false);
    }

    private void reapBackgroundJobs(boolean printOnlyDone) {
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

            if (job.process.isAlive()) {
                if (!printOnlyDone) {
                    String statusField = String.format("%-24s", "Running");
                    System.out.println("[" + job.jobNumber + "]" + marker + "  " + statusField + job.command + " &");
                }
            } else {
                String statusField = String.format("%-24s", "Done");
                System.out.println("[" + job.jobNumber + "]" + marker + "  " + statusField + job.command);
                toRemove.add(job);
            }
        }

        backgroundJobs.removeAll(toRemove);
    }

    private void handleType(String[] parts) {
        if (parts.length < 2) {
            System.out.println("type: missing argument");
            return;
        }

        String target = parts[1];

        if (BUILTINS.contains(target)) {
            System.out.println(target + " is a shell builtin");
            return;
        }

        String executablePath = findExecutable(target);
        if (executablePath != null) {
            System.out.println(target + " is " + executablePath);
            return;
        }

        System.out.println(target + ": not found");
    }

    private String findExecutable(String command) {
        String pathEnvironment = System.getenv("PATH");
        if (pathEnvironment == null) {
            return null;
        }

        for (String directory : pathEnvironment.split(File.pathSeparator)) {
            Path path = Paths.get(directory, command);
            if (Files.exists(path) && Files.isExecutable(path)) {
                return path.toString();
            }
        }

        return null;
    }

    private void executeExternalCommand(String[] parts, String redirectFile, boolean isAppend, int redirectStream, boolean isBackground) throws IOException {
        ProcessBuilder pb = new ProcessBuilder(parts);
        pb.directory(new File(System.getProperty("user.dir")));
        
        if (redirectFile != null) {
            File file = new File(redirectFile);
            File parent = file.getParentFile();
            if (parent != null) {
                parent.mkdirs(); // Create parent directories if needed
            }
            
            if (redirectStream == 1) { // Redirect stdout
                if (isAppend) {
                    pb.redirectOutput(ProcessBuilder.Redirect.appendTo(file));
                } else {
                    pb.redirectOutput(ProcessBuilder.Redirect.to(file));
                }
                pb.redirectError(ProcessBuilder.Redirect.INHERIT);
            } else if (redirectStream == 2) { // Redirect stderr
                if (isAppend) {
                    pb.redirectError(ProcessBuilder.Redirect.appendTo(file));
                } else {
                    pb.redirectError(ProcessBuilder.Redirect.to(file));
                }
                pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
            }
            pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
        } else {
            pb.inheritIO();
        }
        
        Process p = pb.start();
        if (isBackground) {
            long pid = p.pid();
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
            backgroundJobs.add(new JobInfo(jobNum, pid, p, String.join(" ", parts)));
        } else {
            try {
                p.waitFor();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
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
        String command;

        JobInfo(int jobNumber, long pid, Process process, String command) {
            this.jobNumber = jobNumber;
            this.pid = pid;
            this.process = process;
            this.command = command;
        }
    }
}
