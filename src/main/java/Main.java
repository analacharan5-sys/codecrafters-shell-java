import java.io.FileWriter;
import java.io.PrintWriter;
import java.io.File;

// When parsing the command, check for append redirection
String command = input.trim();
String outputFile = null;
boolean appendMode = false;

// Check for append redirection (>> or 1>>)
// Important: Check for >> BEFORE checking for > to avoid false matches
if (command.contains(" 1>> ")) {
    String[] parts = command.split(" 1>> ", 2);
    command = parts[0].trim();
    outputFile = parts[1].trim();
    appendMode = true;
} else if (command.contains(" >> ")) {
    String[] parts = command.split(" >> ", 2);
    command = parts[0].trim();
    outputFile = parts[1].trim();
    appendMode = true;
} else if (command.contains(" 1> ")) {
    String[] parts = command.split(" 1> ", 2);
    command = parts[0].trim();
    outputFile = parts[1].trim();
    appendMode = false;
} else if (command.contains(" > ")) {
    String[] parts = command.split(" > ", 2);
    command = parts[0].trim();
    outputFile = parts[1].trim();
    appendMode = false;
}

// When writing output to file:
if (outputFile != null) {
    File file = new File(outputFile);
    // Create parent directories if needed
    file.getParentFile().mkdirs();
    
    // FileWriter's second parameter controls append mode
    try (PrintWriter writer = new PrintWriter(new FileWriter(file, appendMode))) {
        writer.println(output);
    }
} else {
    System.out.println(output);
}
