package com.contacts.dedup;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Command-line entry point.
 *
 * Usage:
 *   java -jar duplicate-contacts.jar <input.csv> [output.csv]
 *   java -jar duplicate-contacts.jar --input <input.csv> [--output <output.csv>]
 *   java -jar duplicate-contacts.jar            (asks for the input path)
 *
 * Output defaults to <input>_deduplicated.csv; rejected rows go to <output>_rejected.csv.
 */
public final class DeduplicateContactsApp {

    static final String USAGE = """
            Usage:
              java -jar duplicate-contacts.jar <input.csv> [output.csv]
              java -jar duplicate-contacts.jar -i <input.csv> [-o <output.csv>]
              java -jar duplicate-contacts.jar          (prompts for the input file)

            Options:
              -i, --input <file>    CSV to deduplicate (id,name,email,phone,city)
              -o, --output <file>   result file (default: <input>_deduplicated.csv)
              -h, --help            show this help""";

    /** Parsed command line; input is null when it was not given. */
    record Options(String input, String output, boolean help) {}

    public static void main(String[] args) throws IOException {
        Options opts;
        try {
            opts = parseArgs(args);
        } catch (IllegalArgumentException e) {
            exit(2, e.getMessage() + "\n\n" + USAGE);
            return;
        }
        if (opts.help()) {
            System.out.println(USAGE);
            return;
        }

        String inputArg = opts.input() != null ? opts.input() : promptForInput();
        if (inputArg == null || inputArg.isBlank()) {
            exit(2, "No input file given.\n\n" + USAGE);
            return;
        }

        Path input = toPath(inputArg);
        if (!Files.exists(input)) {
            exit(1, "Input file not found: " + input.toAbsolutePath());
            return;
        }
        if (!Files.isRegularFile(input) || !Files.isReadable(input)) {
            exit(1, "Input is not a readable file: " + input.toAbsolutePath());
            return;
        }

        Path output = opts.output() != null ? toPath(opts.output()) : withSuffix(input, "_deduplicated");
        Path outDir = output.toAbsolutePath().getParent();
        if (outDir != null && !Files.isDirectory(outDir)) {
            exit(1, "Output directory does not exist: " + outDir);
            return;
        }
        Path rejectedFile = withSuffix(output, "_rejected");

        DeduplicationService.Result r;
        try {
            r = DeduplicationService.process(Files.readAllLines(input, StandardCharsets.UTF_8));
        } catch (MalformedInputException e) {
            exit(1, "Input file is not valid UTF-8: " + input.toAbsolutePath());
            return;
        } catch (IllegalArgumentException e) {
            exit(1, "Cannot process " + input.toAbsolutePath() + ": " + e.getMessage());
            return;
        }

        Files.writeString(output, CsvSupport.toCsv(r.output()), StandardCharsets.UTF_8);

        List<List<String>> rejectedRows = new ArrayList<>();
        rejectedRows.add(List.of("line", "reason", "raw_row"));
        r.rejected().forEach(x -> rejectedRows.add(List.of(String.valueOf(x.line()), x.reason(), x.raw())));
        Files.writeString(rejectedFile, CsvSupport.toCsv(rejectedRows), StandardCharsets.UTF_8);

        printReport(r, output, rejectedFile);
    }

    /** Accepts positional (input [output]) and named (-i/--input, -o/--output) arguments. */
    static Options parseArgs(String[] args) {
        String input = null, output = null;
        boolean help = false;
        List<String> positional = new ArrayList<>();
        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            switch (a) {
                case "-h", "--help" -> help = true;
                case "-i", "--input" -> input = requireValue(args, ++i, a);
                case "-o", "--output" -> output = requireValue(args, ++i, a);
                default -> {
                    if (a.startsWith("--input=")) input = a.substring("--input=".length());
                    else if (a.startsWith("--output=")) output = a.substring("--output=".length());
                    else if (a.startsWith("-") && a.length() > 1) throw new IllegalArgumentException("Unknown option: " + a);
                    else positional.add(a);
                }
            }
        }
        // Positional values fill whichever of input/output was not given by name, in that order.
        for (String p : positional) {
            if (input == null) input = p;
            else if (output == null) output = p;
            else throw new IllegalArgumentException("Too many arguments: " + p);
        }
        return new Options(input, output, help);
    }

    private static String requireValue(String[] args, int i, String option) {
        if (i >= args.length || args[i].startsWith("-")) {
            throw new IllegalArgumentException("Missing file after " + option);
        }
        return args[i];
    }

    /** Strips surrounding quotes and expands a leading ~ to the user's home directory. */
    static Path toPath(String raw) {
        String s = raw.trim();
        if (s.length() >= 2 && (s.startsWith("\"") && s.endsWith("\"") || s.startsWith("'") && s.endsWith("'"))) {
            s = s.substring(1, s.length() - 1);
        }
        if (s.equals("~") || s.startsWith("~/")) s = System.getProperty("user.home") + s.substring(1);
        return Path.of(s);
    }

    private static String promptForInput() throws IOException {
        System.out.print("Path to the contacts CSV file: ");
        System.out.flush();
        return new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)).readLine();
    }

    private static void exit(int code, String message) {
        System.err.println(message);
        System.exit(code);
    }

    private static void printReport(DeduplicationService.Result r, Path output, Path rejectedFile) {
        System.out.println("=== Consistency check ===");
        System.out.println("Rows read: " + (r.contacts().size() + r.rejected().size())
                + ", valid: " + r.contacts().size() + ", rejected: " + r.rejected().size());
        r.rejected().forEach(x -> System.out.println("  REJECTED line " + x.line() + ": " + x.reason()));
        r.warnings().forEach(w -> System.out.println("  WARNING  " + w));

        System.out.println("\n=== Merged duplicates ===");
        r.mergeLog().forEach(m -> System.out.println("  " + m));

        System.out.println("\n=== Needs manual review (NOT merged) ===");
        r.review().forEach(x -> System.out.println("  " + x));

        System.out.println("\nResult: " + r.contacts().size() + " contacts -> " + r.uniqueCount()
                + " unique. Written to " + output);
        System.out.println("Rejected rows written to " + rejectedFile);
    }

    /** contacts.csv + "_deduplicated" -> contacts_deduplicated.csv */
    static Path withSuffix(Path file, String suffix) {
        String name = file.getFileName().toString();
        String base = name.toLowerCase().endsWith(".csv") ? name.substring(0, name.length() - 4) : name;
        return file.resolveSibling(base + suffix + ".csv");
    }
}
