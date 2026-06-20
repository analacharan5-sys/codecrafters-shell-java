import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

public class Shell {
    private PrintStream originalOut;
    private PrintStream originalErr;

    public Shell() {
        this.originalOut = System.out;
        this.originalErr = System.err;
    }

    public static void main(String[] args) throws IOException {
        Shell shell = new Shell();
        shell.run();
    }

    private void run() throws IOException {
        BufferedReader reader = new BufferedReader(new InputStreamReader(System.in));
        String line;

        while ((line = reader.readLine()) != null) {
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

        // Setup output redirection if needed
        PrintStream redirectedOut = originalOut;
        FileOutputStream fos = null;

        if (redirectFile != null) {
            try {
                // Create file if it doesn't exist, and open in append or overwrite mode
                File file = new File(redirectFile);
                file.getParentFile().mkdirs(); // Create parent directories if needed
                fos = new FileOutputStream(file, isAppend);
                redirectedOut = new PrintStream(fos);
                System.setOut(redirectedOut);
            } catch (IOException e) {
                System.setOut(originalOut);
                originalErr.println("Error opening file for redirection: " + e.getMessage());
                return;
            }
        }

        try {
            executeActualCommand(actualCommand);
        } finally {
            // Restore stdout
            System.setOut(originalOut);
            if (fos != null) {
                try {
                    redirectedOut.flush();
                    redirectedOut.close();
                } catch (IOException e) {
                    originalErr.println("Error closing redirected output: " + e.getMessage());
                }
            }
        }
    }

    private RedirectionInfo parseRedirection(String command) {
        // Check for >> (append) first
        Pattern appendPattern = Pattern.compile("^(.+?)\\s+1?>>\\s+(.+)$");
        Matcher appendMatcher = appendPattern.matcher(command);

        if (appendMatcher.find()) {
            return new RedirectionInfo(
                appendMatcher.group(1).trim(),
                appendMatcher.group(2).trim(),
                true
            );
        }

        // Check for > (overwrite)
        Pattern overwritePattern = Pattern.compile("^(.+?)\\s+1?>\\s+(.+)$");
        Matcher overwriteMatcher = overwritePattern.matcher(command);

        if (overwriteMatcher.find()) {
            return new RedirectionInfo(
                overwriteMatcher.group(1).trim(),
                overwriteMatcher.group(2).trim(),
                false
            );
        }

        // No redirection
        return new RedirectionInfo(command, null, false);
    }

    private void executeActualCommand(String command) {
        String[] parts = command.split("\\s+");
        
        if (parts.length == 0) {
            return;
        }
        
        // Handle built-in commands
        if (parts[0].equals("echo")) {
            handleEcho(parts);
            return;
        }

        if (parts[0].equals("cat")) {
            try {
                handleCat(parts);
            } catch (IOException e) {
                originalErr.println("cat: " + e.getMessage());
            }
            return;
        }

        if (parts[0].equals("ls")) {
            try {
                handleLs(parts);
            } catch (IOException e) {
                originalErr.println("ls: " + e.getMessage());
            }
            return;
        }

        if (parts[0].equals("exit")) {
            System.exit(parts.length > 1 ? Integer.parseInt(parts[1]) : 0);
        }

        if (parts[0].equals("pwd")) {
            System.out.println(System.getProperty("user.dir"));
            return;
        }

        if (parts[0].equals("cd")) {
            if (parts.length < 2) {
                System.out.println("cd: missing argument");
                return;
            }
            try {
                File dir = new File(parts[1]);
                if (dir.exists() && dir.isDirectory()) {
                    System.setProperty("user.dir", dir.getAbsolutePath());
                } else {
                    originalErr.println("cd: no such file or directory");
                }
            } catch (Exception e) {
                originalErr.println("cd: " + e.getMessage());
            }
            return;
        }

        // Try to execute as external command
        try {
            executeExternalCommand(parts);
        } catch (IOException e) {
            originalErr.println("Error executing command: " + e.getMessage());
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

    private void handleCat(String[] parts) throws IOException {
        if (parts.length < 2) {
            originalErr.println("cat: missing file argument");
            return;
        }

        for (int i = 1; i < parts.length; i++) {
            File file = new File(parts[i]);
            if (!file.exists()) {
                originalErr.println("cat: " + parts[i] + ": No such file or directory");
                continue;
            }

            try (BufferedReader br = new BufferedReader(new FileReader(file))) {
                String line;
                while ((line = br.readLine()) != null) {
                    System.out.println(line);
                }
            }
        }
    }

    private void handleLs(String[] parts) throws IOException {
        String path = ".";
        if (parts.length > 1) {
            path = parts[1];
        }

        File dir = new File(path);
        if (!dir.exists()) {
            originalErr.println("ls: cannot access '" + path + "': No such file or directory");
            return;
        }

        if (!dir.isDirectory()) {
            System.out.println(dir.getName());
            return;
        }

        File[] files = dir.listFiles();
        if (files != null) {
            Arrays.sort(files);
            for (File file : files) {
                System.out.println(file.getName());
            }
        }
    }

    private void executeExternalCommand(String[] parts) throws IOException {
        ProcessBuilder pb = new ProcessBuilder(parts);
        pb.inheritIO();
        Process p = pb.start();
        try {
            p.waitFor();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    static class RedirectionInfo {
        String command;
        String file;
        boolean isAppend;

        RedirectionInfo(String command, String file, boolean isAppend) {
            this.command = command;
            this.file = file;
            this.isAppend = isAppend;
        }
    }
}