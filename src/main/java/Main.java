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
        
        // Initialize the Shell's Current Working Directory
        Path cwd = Paths.get(System.getProperty("user.dir")).toAbsolutePath();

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

            // Parse Redirection Operators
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

            List<String> argList = parseArguments(commandPart);
            if (argList.isEmpty()) continue;
            
            String[] cmdArgs = argList.toArray(new String[0]);
            String command = cmdArgs[0];

            // Built-in command: cd
            if (command.equals("cd")) {
                String dirArg = cmdArgs.length > 1 ? cmdArgs[1] : "~";
                
                if (dirArg.startsWith("~")) {
                    dirArg = dirArg.replaceFirst("~", System.getenv("HOME"));
                }
                
                Path targetPath = cwd.resolve(dirArg).normalize();
                
                if (Files.exists(targetPath) && Files.isDirectory(targetPath)) {
                    cwd = targetPath;
                } else {
                    System.out.println("cd: " + cmdArgs[1] + ": No such file or directory");
                }
            }
            // Built-in command: echo
            else if (command.equals("echo")) {
                String outputText = "";
                if (argList.size() > 1) {
                    outputText = String.join(" ", argList.subList(1, argList.size()));
                }
                
                if (outFile != null && !isStderr) {
                    Path path = cwd.resolve(outFile).normalize();
                    if (isAppend) {
                        Files.writeString(path, outputText + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                    } else {
                        Files.writeString(path, outputText + "\n", StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
                    }
                } else {
                    System.out.println(outputText);
                    
                    if (outFile != null && isStderr) {
                        Path path = cwd.resolve(outFile).normalize();
                        if (isAppend) {
                            Files.writeString(path, "", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                        } else {
                            Files.writeString(path, "", StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
                        }
                    }
                }
            } 
            // External commands
            else {
                try {
                    ProcessBuilder pb = new ProcessBuilder(cmdArgs);
                    pb.directory(cwd.toFile()); 
                    
                    if (outFile != null) {
                        File f = cwd.resolve(outFile).normalize().toFile();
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

    private static List<String> parseArguments(String input) {
        List<String> args = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inSingle = false;
        boolean inDouble = false;
        boolean escaped = false;
        boolean inArg = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            if (inSingle) {
                if (c == '\'') inSingle = false;
                else current.append(c);
                inArg = true;
            } else if (inDouble) {
                if (escaped) {
                    if (c == '\\' || c == '"' || c == '$' || c == '\n') current.append(c);
                    else current.append('\\').append(c);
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
                    if (inArg) {
                        args.add(current.toString());
                        current.setLength(0);
                        inArg = false;
                    }
                } else {
                    current.append(c);
                    inArg = true;
                }
            }
        }
        
        if (inArg) args.add(current.toString());
        
        return args;
    }
}