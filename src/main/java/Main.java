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
            String input = scanner.nextLine();
            
            // Handle exit command
            if (input.equals("exit 0")) {
                break;
            }

            // 1. Initialize redirection state
            String commandPart = input;
            String outFile = null;
            boolean isAppend = false;

            // 2. Parse the input for redirection operators
            // Check for append (>> or 1>>) BEFORE overwrite (> or 1>)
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
            }

            String[] cmdArgs = commandPart.split(" ");
            String command = cmdArgs[0];

            // 3. Execute built-in command: echo
            if (command.equals("echo")) {
                // Extract everything after "echo "
                String outputText = commandPart.length() > 5 ? commandPart.substring(5) : "";
                
                if (outFile != null) {
                    Path path = Paths.get(outFile);
                    if (isAppend) {
                        // Create file if it doesn't exist, and APPEND to it
                        Files.writeString(path, outputText + "\n", 
                            StandardOpenOption.CREATE, 
                            StandardOpenOption.APPEND);
                    } else {
                        // Create file, and TRUNCATE (overwrite) it
                        Files.writeString(path, outputText + "\n", 
                            StandardOpenOption.CREATE, 
                            StandardOpenOption.TRUNCATE_EXISTING, 
                            StandardOpenOption.WRITE);
                    }
                } else {
                    // No redirection, print to console
                    System.out.println(outputText);
                }
            } 
            // 4. Execute external commands (ls, cat, etc.)
            else {
                try {
                    ProcessBuilder pb = new ProcessBuilder(cmdArgs);
                    
                    if (outFile != null) {
                        File f = new File(outFile);
                        if (isAppend) {
                            // Tell the OS to append standard output to the file
                            pb.redirectOutput(ProcessBuilder.Redirect.appendTo(f));
                        } else {
                            // Tell the OS to overwrite the file
                            pb.redirectOutput(ProcessBuilder.Redirect.to(f));
                        }
                    } else {
                        // Inherit console output if no redirection
                        pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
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