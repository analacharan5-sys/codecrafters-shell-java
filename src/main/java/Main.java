import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            if (!scanner.hasNextLine()) break;
            String input = scanner.nextLine();
            
            if (input.equals("exit 0")) {
                break;
            }

            String commandPart = input;
            String outFile = null;
            boolean isAppend = false;
            boolean isStderr = false;

            // 1. Parse operators for Redirection
            if (input.contains(" >> ")) {
                String[] parts = input.split(" >> ");
                commandPart = parts[0].trim();
                outFile = parts[1].trim();
                isAppend = true;
            } else if (input.contains(" 1>> ")) {
                String[] parts = input.split(" 1>> ");
                commandPart = parts[0].trim();
                outFile = parts[1].trim();
                isAppend = true;
            } else if (input.contains(" 2>> ")) {
                String[] parts = input.split(" 2>> ");
                commandPart = parts[0].trim();
                outFile = parts[1].trim();
                isAppend = true;
                isStderr = true;
            } else if (input.contains(" > ")) {
                String[] parts = input.split(" > ");
                commandPart = parts[0].trim();
                outFile = parts[1].trim();
                isAppend = false;
            } else if (input.contains(" 1> ")) {
                String[] parts = input.split(" 1> ");
                commandPart = parts[0].trim();
                outFile = parts[1].trim();
                isAppend = false;
            } else if (input.contains(" 2> ")) {
                String[] parts = input.split(" 2> ");
                commandPart = parts[0].trim();
                outFile = parts[1].trim();
                isAppend = false;
                isStderr = true;
            }

            // 2. Parse arguments respecting quotes instead of blind splitting
            List<String> argList = parseArguments(commandPart);
            if (argList.isEmpty()) continue;
            
            String[] cmdArgs = argList.toArray(new String[0]);
            String command = cmdArgs[0];

            // 3. Execute built-in command: echo
            if (command.equals("echo")) {
                // Re-join parsed arguments with a single space. 
                // This naturally drops extra spaces outside quotes, perfectly mirroring real shell behavior.
                String outputText = "";
                if (argList.size() > 1) {
                    outputText = String.join(" ", argList.subList(1, argList.size()));
                }
                
                if (outFile != null && !isStderr) {
                    Path path = Paths.get(outFile);
                    if (isAppend) {
                        Files.writeString(path, outputText + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                    } else {
                        Files.writeString(path, outputText + "\n", StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
                    }
                } else {
                    System.out.println(outputText);
                    
                    if (outFile != null && isStderr) {
                        Path path = Paths.get(outFile);
                        if (isAppend) {
                            Files.writeString(path, "", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                        } else {
                            Files.writeString(path, "", StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
                        }
                    }
                }
            } 
            // 4. Execute external commands
            else {
                try {
                    ProcessBuilder pb = new ProcessBuilder(cmdArgs);
                    
                    if (outFile != null) {
                        File f = new File(outFile);
                        if (isStderr) {
                            if (isAppend) pb.redirectError(ProcessBuilder.Redirect.appendTo(f));
                            else pb.redirectError(ProcessBuilder.Redirect.to(f));
                            pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                        } else {
                            if (isAppend) pb.redirectOutput(ProcessBuilder.Redirect.appendTo(f));
                            else pb.redirectOutput(ProcessBuilder.Redirect.to(f));
                            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                        }
                    } else {
                        pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                        pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                    }
                    
                    Process process = pb.start();
                    process.waitFor();
                } catch (Exception e) {
                    System.out.println(command + ": command not found");
                }
            }
        }
        scanner.close();
    }

    /**
     * Parses a command string into a list of arguments, respecting single quotes,
     * double quotes, and backslash escapes.
     */
    private static List<String> parseArguments(String input) {
        List<String> args = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inSingle = false;
        boolean inDouble = false;
        boolean escaped = false;
        boolean inArg = false; // Tracks if we've started building an argument

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            if (inSingle) {
                // Inside single quotes, everything is literal. Only another single quote ends it.
                if (c == '\'') {
                    inSingle = false;
                } else {
                    current.append(c);
                }
                inArg = true;
            } else if (inDouble) {
                if (escaped) {
                    // Inside double quotes, only specific characters are typically escaped
                    if (c == '\\' || c == '"' || c == '$' || c == '\n') {
                        current.append(c);
                    } else {
                        current.append('\\').append(c);
                    }
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == '"') {
                    inDouble = false;
                } else {
                    current.append(c);
                }
                inArg = true;
            } else {
                // Outside any quotes
                if (escaped) {
                    current.append(c);
                    escaped = false;
                    inArg = true;
                } else if (c == '\\') {
                    escaped = true;
                    inArg = true;
                } else if (c == '\'') {
                    inSingle = true;
                    inArg = true;
                } else if (c == '"') {
                    inDouble = true;
                    inArg = true;
                } else if (c == ' ') {
                    // Space separates arguments, unless we haven't started one yet
                    if (inArg) {
                        args.add(current.toString());
                        current.setLength(0); // Clear the builder for the next argument
                        inArg = false;
                    }
                } else {
                    current.append(c);
                    inArg = true;
                }
            }
        }
        
        // Add the final argument if the string didn't end with a space
        if (inArg) {
            args.add(current.toString());
        }
        
        return args;
    }
}