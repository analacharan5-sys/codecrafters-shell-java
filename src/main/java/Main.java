import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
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

            // 1. Parse operators: check append (>>), then overwrite (>)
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

            String[] cmdArgs = commandPart.split(" ");
            String command = cmdArgs[0];

            // 2. Execute built-in command: echo
            if (command.equals("echo")) {
                String outputText = commandPart.length() > 5 ? commandPart.substring(5) : "";
                
                // If stdout is redirected
                if (outFile != null && !isStderr) {
                    Path path = Paths.get(outFile);
                    if (isAppend) {
                        Files.writeString(path, outputText + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                    } else {
                        Files.writeString(path, outputText + "\n", StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
                    }
                } else {
                    // Standard output prints to console
                    System.out.println(outputText);
                    
                    // If stderr was redirected instead, we still need to create the empty target file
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
            // 3. Execute external commands (ls, cat, etc.)
            else {
                try {
                    ProcessBuilder pb = new ProcessBuilder(cmdArgs);
                    
                    if (outFile != null) {
                        File f = new File(outFile);
                        
                        // Handle Stderr Redirection (2> or 2>>)
                        if (isStderr) {
                            if (isAppend) {
                                pb.redirectError(ProcessBuilder.Redirect.appendTo(f));
                            } else {
                                pb.redirectError(ProcessBuilder.Redirect.to(f));
                            }
                            // Keep stdout printing to the console
                            pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                        } 
                        // Handle Stdout Redirection (> or >>)
                        else {
                            if (isAppend) {
                                pb.redirectOutput(ProcessBuilder.Redirect.appendTo(f));
                            } else {
                                pb.redirectOutput(ProcessBuilder.Redirect.to(f));
                            }
                            // Keep stderr printing to the console
                            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                        }
                    } else {
                        // Inherit both if no redirection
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
}