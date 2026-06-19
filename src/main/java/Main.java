import java.io.File;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;
import java.util.Set;

public class Main {

    private static Path currentDirectory = Path.of(System.getProperty("user.dir"));

    private static Path findExecutable(String command) {
        String pathEnv = System.getenv("PATH");

        if (pathEnv == null) {
            return null;
        }

        for (String dir : pathEnv.split(File.pathSeparator)) {
            Path path = Path.of(dir, command);

            if (Files.isRegularFile(path) && Files.isExecutable(path)) {
                return path;
            }
        }

        return null;
    }

    private static String[] parseCommand(String input) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            if (inDoubleQuotes && c == '\\') {
                if (i + 1 < input.length()) {
                    char next = input.charAt(i + 1);

                    if (next == '"' || next == '\\' || next == '$' || next == '`') {
                        current.append(next);
                        i++;
                    } else {
                        current.append('\\');
                    }
                } else {
                    current.append('\\');
                }
            } else if (!inSingleQuotes && !inDoubleQuotes && c == '\\') {
                if (i + 1 < input.length()) {
                    current.append(input.charAt(i + 1));
                    i++;
                }
            } else if (c == '\'' && !inDoubleQuotes) {
                inSingleQuotes = !inSingleQuotes;
            } else if (c == '"' && !inSingleQuotes) {
                inDoubleQuotes = !inDoubleQuotes;
            } else if (Character.isWhitespace(c) && !inSingleQuotes && !inDoubleQuotes) {
                if (current.length() > 0) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }
            } else {
                current.append(c);
            }
        }

        if (current.length() > 0) {
            tokens.add(current.toString());
        }

        return tokens.toArray(new String[0]);
    }

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        Set<String> builtins = Set.of("echo", "exit", "type", "pwd", "cd");

        while (true) {
            System.out.print("$ ");

            String input = scanner.nextLine();

            if (input.isEmpty()) {
                continue;
            }

            String[] parsed = parseCommand(input);

            String stdoutFile = null;
            String stderrFile = null;

            List<String> argsList = new ArrayList<>();

            for (int i = 0; i < parsed.length; i++) {
                if (parsed[i].equals(">") || parsed[i].equals("1>")) {
                    if (i + 1 < parsed.length) {
                        stdoutFile = parsed[i + 1];
                    }
                    i++;
                } else if (parsed[i].equals("2>")) {
                    if (i + 1 < parsed.length) {
                        stderrFile = parsed[i + 1];
                    }
                    i++;
                } else {
                    argsList.add(parsed[i]);
                }
            }

            if (argsList.isEmpty()) {
                continue;
            }

            String[] parts = argsList.toArray(new String[0]);
            String command = parts[0];

            PrintStream out = System.out;
            PrintStream err = System.err;

            try {
                if (stdoutFile != null) {
                    Path path = Path.of(stdoutFile);
                    if (!path.isAbsolute()) {
                        path = currentDirectory.resolve(path);
                    }

                    if (path.getParent() != null) {
                        Files.createDirectories(path.getParent());
                    }

                    out = new PrintStream(path.toFile());
                }

                if (stderrFile != null) {
                    Path path = Path.of(stderrFile);
                    if (!path.isAbsolute()) {
                        path = currentDirectory.resolve(path);
                    }

                    if (path.getParent() != null) {
                        Files.createDirectories(path.getParent());
                    }

                    err = new PrintStream(path.toFile());
                }

                if (command.equals("exit")) {
                    break;
                } else if (command.equals("echo")) {
                    for (int i = 1; i < parts.length; i++) {
                        if (i > 1) {
                            out.print(" ");
                        }
                        out.print(parts[i]);
                    }
                    out.println();
                } else if (command.equals("pwd")) {
                    out.println(currentDirectory);
                } else if (command.equals("cd")) {
                    if (parts.length > 1) {
                        Path target;

                        if (parts[1].equals("~")) {
                            target = Path.of(System.getenv("HOME"));
                        } else {
                            target = Path.of(parts[1]);

                            if (!target.isAbsolute()) {
                                target = currentDirectory.resolve(target);
                            }

                            target = target.normalize();
                        }

                        if (Files.isDirectory(target)) {
                            currentDirectory = target;
                        } else {
                            err.println("cd: " + parts[1] + ": No such file or directory");
                        }
                    }
                } else if (command.equals("type")) {
                    if (parts.length > 1) {
                        String target = parts[1];

                        if (builtins.contains(target)) {
                            out.println(target + " is a shell builtin");
                        } else {
                            Path executable = findExecutable(target);

                            if (executable != null) {
                                out.println(target + " is " + executable);
                            } else {
                                out.println(target + ": not found");
                            }
                        }
                    }
                } else {
                    Path executable = findExecutable(command);

                    if (executable != null) {
                        ProcessBuilder pb = new ProcessBuilder(parts);
                        pb.directory(currentDirectory.toFile());

                        if (stdoutFile != null) {
                            Path path = Path.of(stdoutFile);
                            if (!path.isAbsolute()) {
                                path = currentDirectory.resolve(path);
                            }
                            pb.redirectOutput(path.toFile());
                        } else {
                            pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                        }

                        if (stderrFile != null) {
                            Path path = Path.of(stderrFile);
                            if (!path.isAbsolute()) {
                                path = currentDirectory.resolve(path);
                            }
                            pb.redirectError(path.toFile());
                        } else {
                            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                        }

                        pb.redirectInput(ProcessBuilder.Redirect.INHERIT);

                        Process process = pb.start();
                        process.waitFor();
                    } else {
                        err.println(command + ": command not found");
                    }
                }
            } finally {
                if (out != System.out) {
                    out.close();
                }

                if (err != System.err) {
                    err.close();
                }
            }
        }

        scanner.close();
    }
}