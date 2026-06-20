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

            String input = scanner.nextLine();

            if (input.trim().isEmpty()) {
                continue;
            }

            if (input.trim().equals("exit 0")) {
                break;
            }

            // stderr redirection (2>)
            if (input.contains("2>")) {
                String[] parts = input.split("2>", 2);

                String commandPart = parts[0].trim();
                String fileName = parts[1].trim();

                String[] tokens = commandPart.split("\\s+");

                if (tokens[0].equals("echo")) {
                    String stdout = String.join(
                            " ",
                            Arrays.copyOfRange(tokens, 1, tokens.length)
                    ) + "\n";

                    Files.writeString(
                            Paths.get(fileName),
                            "",
                            StandardOpenOption.CREATE,
                            StandardOpenOption.TRUNCATE_EXISTING
                    );

                    System.out.print(stdout);
                    continue;
                }

                if (tokens[0].equals("pwd")) {
                    String stdout = System.getProperty("user.dir") + "\n";

                    Files.writeString(
                            Paths.get(fileName),
                            "",
                            StandardOpenOption.CREATE,
                            StandardOpenOption.TRUNCATE_EXISTING
                    );

                    System.out.print(stdout);
                    continue;
                }

                if (tokens[0].equals("type")) {
                    String stdout = executeCommand(commandPart);

                    Files.writeString(
                            Paths.get(fileName),
                            "",
                            StandardOpenOption.CREATE,
                            StandardOpenOption.TRUNCATE_EXISTING
                    );

                    System.out.print(stdout);
                    continue;
                }

                Process process = new ProcessBuilder(tokens).start();

                String stdout;
                String stderr;

                try (InputStream is = process.getInputStream();
                     InputStream es = process.getErrorStream()) {

                    stdout = new String(is.readAllBytes());
                    stderr = new String(es.readAllBytes());
                }

                process.waitFor();

                Files.writeString(
                        Paths.get(fileName),
                        stderr,
                        StandardOpenOption.CREATE,
                        StandardOpenOption.TRUNCATE_EXISTING
                );

                System.out.print(stdout);
                continue;
            }

            // stdout append (1>>)
            if (input.contains("1>>")) {
                String[] parts = input.split("1>>", 2);

                String commandPart = parts[0].trim();
                String fileName = parts[1].trim();

                String output = executeCommand(commandPart);

                Files.writeString(
                        Paths.get(fileName),
                        output,
                        StandardOpenOption.CREATE,
                        StandardOpenOption.APPEND
                );

                continue;
            }

            // stdout append (>>)
            if (input.contains(">>")) {
                String[] parts = input.split(">>", 2);

                String commandPart = parts[0].trim();
                String fileName = parts[1].trim();

                String output = executeCommand(commandPart);

                Files.writeString(
                        Paths.get(fileName),
                        output,
                        StandardOpenOption.CREATE,
                        StandardOpenOption.APPEND
                );

                continue;
            }

            // stdout overwrite (1>)
            if (input.contains("1>")) {
                String[] parts = input.split("1>", 2);

                String commandPart = parts[0].trim();
                String fileName = parts[1].trim();

                String output = executeCommand(commandPart);

                Files.writeString(
                        Paths.get(fileName),
                        output,
                        StandardOpenOption.CREATE,
                        StandardOpenOption.TRUNCATE_EXISTING
                );

                continue;
            }

            // stdout overwrite (>)
            if (input.contains(">")) {
                String[] parts = input.split(">", 2);

                String commandPart = parts[0].trim();
                String fileName = parts[1].trim();

                String output = executeCommand(commandPart);

                Files.writeString(
                        Paths.get(fileName),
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
        String[] tokens = commandLine.trim().split("\\s+");

        if (tokens.length == 0) {
            return "";
        }

        String command = tokens[0];

        if (command.equals("echo")) {
            return String.join(
                    " ",
                    Arrays.copyOfRange(tokens, 1, tokens.length)
            ) + "\n";
        }

        if (command.equals("pwd")) {
            return System.getProperty("user.dir") + "\n";
        }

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

        try {
            Process process = new ProcessBuilder(tokens).start();

            String output;

            try (InputStream is = process.getInputStream()) {
                output = new String(is.readAllBytes());
            }

            process.waitFor();

            return output;
        } catch (Exception e) {
            return command + ": command not found\n";
        }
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