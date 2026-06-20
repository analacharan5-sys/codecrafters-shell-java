Copy from the first `import` through the final `}`. Do not include any backticks.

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

                if (input.contains("2>")) {
                    String[] parts = input.split("2>", 2);
                    redirectStderr(parts[0].trim(), parts[1].trim());
                    continue;
                }

                if (input.contains("1>>")) {
                    String[] parts = input.split("1>>", 2);
                    redirectStdout(
                            parts[0].trim(),
                            parts[1].trim(),
                            true
                    );
                    continue;
                }

                if (input.contains(">>")) {
                    String[] parts = input.split(">>", 2);
                    redirectStdout(
                            parts[0].trim(),
                            parts[1].trim(),
                            true
                    );
                    continue;
                }

                if (input.contains("1>")) {
                    String[] parts = input.split("1>", 2);
                    redirectStdout(
                            parts[0].trim(),
                            parts[1].trim(),
                            false
                    );
                    continue;
                }

                if (input.contains(">")) {
                    String[] parts = input.split(">", 2);
                    redirectStdout(
                            parts[0].trim(),
                            parts[1].trim(),
                            false
                    );
                    continue;
                }

                System.out.print(executeCommand(input));
            }
        }

        private static void redirectStdout(
                String commandLine,
                String fileName,
                boolean append
        ) throws Exception {
            String[] tokens = commandLine.split("\\s+");
            Path outputPath = Paths.get(fileName);

            if (isBuiltin(tokens[0])) {
                String output = executeCommand(commandLine);

                if (append) {
                    Files.writeString(
                            outputPath,
                            output,
                            StandardOpenOption.CREATE,
                            StandardOpenOption.APPEND
                    );
                } else {
                    Files.writeString(
                            outputPath,
                            output,
                            StandardOpenOption.CREATE,
                            StandardOpenOption.TRUNCATE_EXISTING
                    );
                }

                return;
            }

            try {
                ProcessBuilder builder = new ProcessBuilder(tokens);

                if (append) {
                    builder.redirectOutput(
                            ProcessBuilder.Redirect.appendTo(
                                    outputPath.toFile()
                            )
                    );
                } else {
                    builder.redirectOutput(
                            ProcessBuilder.Redirect.to(
                                    outputPath.toFile()
                            )
                    );
                }

                builder.redirectError(
                        ProcessBuilder.Redirect.INHERIT
                );

                Process process = builder.start();
                process.waitFor();
            } catch (Exception exception) {
                System.err.println(
                        tokens[0] + ": command not found"
                );
            }
        }

        private static void redirectStderr(
                String commandLine,
                String fileName
        ) throws Exception {
            String[] tokens = commandLine.split("\\s+");
            Path errorPath = Paths.get(fileName);

            if (isBuiltin(tokens[0])) {
                Files.writeString(
                        errorPath,
                        "",
                        StandardOpenOption.CREATE,
                        StandardOpenOption.TRUNCATE_EXISTING
                );

                System.out.print(executeCommand(commandLine));
                return;
            }

            try {
                ProcessBuilder builder = new ProcessBuilder(tokens);

                builder.redirectOutput(
                        ProcessBuilder.Redirect.INHERIT
                );

                builder.redirectError(
                        ProcessBuilder.Redirect.to(
                                errorPath.toFile()
                        )
                );

                Process process = builder.start();
                process.waitFor();
            } catch (Exception exception) {
                Files.writeString(
                        errorPath,
                        tokens[0] + ": command not found\n",
                        StandardOpenOption.CREATE,
                        StandardOpenOption.TRUNCATE_EXISTING
                );
            }
        }

        private static String executeCommand(
                String commandLine
        ) throws Exception {
            String[] tokens = commandLine.trim().split("\\s+");

            if (tokens.length == 0 || tokens[0].isEmpty()) {
                return "";
            }

            String command = tokens[0];

            if (command.equals("echo")) {
                return String.join(
                        " ",
                        Arrays.copyOfRange(
                                tokens,
                                1,
                                tokens.length
                        )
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

                if (BUILTINS.contains(target)
                        || target.equals("exit")) {
                    return target
                            + " is a shell builtin\n";
                }

                String executablePath =
                        findExecutable(target);

                if (executablePath != null) {
                    return target
                            + " is "
                            + executablePath
                            + "\n";
                }

                return target + ": not found\n";
            }

            try {
                ProcessBuilder builder =
                        new ProcessBuilder(tokens);

                builder.redirectError(
                        ProcessBuilder.Redirect.INHERIT
                );

                Process process = builder.start();
                String output;

                try (InputStream inputStream =
                             process.getInputStream()) {
                    output = new String(
                            inputStream.readAllBytes()
                    );
                }

                process.waitFor();
                return output;
            } catch (Exception exception) {
                return command + ": command not found\n";
            }
        }

        private static boolean isBuiltin(String command) {
            return BUILTINS.contains(command);
        }

        private static String findExecutable(String command) {
            String pathEnvironment = System.getenv("PATH");

            if (pathEnvironment == null) {
                return null;
            }

            for (String directory :
                    pathEnvironment.split(
                            File.pathSeparator
                    )) {
                Path path = Paths.get(
                        directory,
                        command
                );

                if (Files.exists(path)
                        && Files.isExecutable(path)) {
                    return path.toString();
                }
            }

            return null;
        }
    }