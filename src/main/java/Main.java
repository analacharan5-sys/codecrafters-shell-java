import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.Scanner;
import java.util.Set;

public class Main {
    private static final Set<String> BUILTINS =
            Set.of("echo", "type", "pwd");

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            System.out.flush();

            if (!scanner.hasNextLine()) {
                break;
            }

            String input = scanner.nextLine().trim();

            if (input.isEmpty()) {
                continue;
            }

            if (input.equals("exit 0")) {
                break;
            }

            // Append redirection (>> or 1>>)
            if (input.contains(">>") || input.contains("1>>")) {
                String operator = input.contains("1>>") ? "1>>" : ">>";

                String[] parts = input.split(java.util.regex.Pattern.quote(operator), 2);

                String commandPart = parts[0].trim();
                String fileName = parts[1].trim();

                String output = executeCommand(commandPart);

                Path path = Paths.get(fileName);

                Files.writeString(
                        path,
                        output,
                        StandardOpenOption.CREATE,
                        StandardOpenOption.APPEND
                );

                continue;
            }

            // Overwrite redirection (>)
            if (input.contains(">")) {
                String[] parts = input.split(">", 2);

                String commandPart = parts[0].trim();
                String fileName = parts[1].trim();

                String output = executeCommand(commandPart);

                Path path = Paths.get(fileName);

                Files.writeString(
                        path,
                        output,
                        StandardOpenOption.CREATE,
                        StandardOpenOption.TRUNCATE_EXISTING
                );

                continue;
            }

            System.out.print(executeCommand(input));
        }
    }

    private static String executeCommand(String commandLine) throws Exception {
        String[] tokens = commandLine.split("\\s+");

        if (tokens.length == 0) {
            return "";
        }

        String command = tokens[0];

        // echo
        if (command.equals("echo")) {
            return String.join(" ",
                    Arrays.copyOfRange(tokens, 1, tokens.length)) + "\n";
        }

        // pwd
        if (command.equals("pwd")) {
            return System.getProperty("user.dir") + "\n";
        }

        // type
        if (command.equals("type")) {
            if (tokens.length < 2) {
                return "";
            }

            String target = tokens[1];

            if (BUILTINS.contains(target) || target.equals("exit")) {
                return target + " is a shell builtin\n";
            }

            String path = findExecutable(target);
            if (path != null) {
                return target + " is " + path + "\n";
            }

            return target + ": not found\n";
        }

        // external commands
        Process process = new ProcessBuilder(tokens)
                .redirectErrorStream(true)
                .start();

        String output;
        try (InputStream is = process.getInputStream()) {
            output = new String(is.readAllBytes());
        }

        process.waitFor();
        return output;
    }

    private static String findExecutable(String command) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv == null) {
            return null;
        }

        for (String dir : pathEnv.split(File.pathSeparator)) {
            Path path = Paths.get(dir, command);

            if (Files.exists(path) && Files.isExecutable(path)) {
                return path.toString();
            }
        }

        return null;
    }
}