import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.io.Reader;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

// Console and file I/O used by the processes and by the simulator itself.
public class SystemCalls {

	// The only reader on standard input. Everything that needs input goes
	// through readInput, so piped input is not lost in a second buffer.
	private static BufferedReader input = new BufferedReader(new InputStreamReader(System.in));

	// where all simulator output goes
	static PrintStream out = System.out;

	// quiet: no per-cycle trace, only the prompts, what the programs print,
	// errors and the summary. dumps: print all 40 words when the layout changes.
	static boolean quiet = false;
	static boolean dumps = true;

	// a line of the per-cycle trace
	public static void trace(String line) {
		if (!quiet)
			out.println(line);
	}

	// a trace line "  label        text"
	public static void field(String label, String text) {
		trace(String.format("  %-12s %s", label, text));
	}

	// A trace line for something that changes a queue or memory. The ">>" and
	// the upper-case tag make these lines easy to find, also with grep.
	public static void event(String tag, String text) {
		trace(String.format("  >> %-9s %s", tag, text));
	}

	// files written and read by the programs live in this folder
	static String filesDir = "files";

	// everything the programs printed, in order (used by the tests)
	static List<String> printed = new ArrayList<>();

	public static void setInput(Reader r) {
		input = new BufferedReader(r);
	}

	public static void reset() {
		printed.clear();
	}

	public static String readInput(String prompt) throws IOException {
		out.println(prompt);
		String line = input.readLine();
		if (line == null)
			throw new IOException("no more input (wanted: " + prompt + ")");
		return line.trim();
	}

	public static void print(String who, String x) {
		printed.add(x);
		if (quiet)
			out.println((who + " prints: " + x).stripTrailing());
		else
			field("output", x);
	}

	public static void printFromTo(String who, int start, int end) {
		StringBuilder sb = new StringBuilder();
		for (int i = start; i <= end; i++) {
			if (sb.length() > 0)
				sb.append(" ");
			sb.append(i);
		}
		print(who, sb.toString());
	}

	public static void writeFile(String x, String y) throws IOException {
		File f = fileFor(x);
		f.getParentFile().mkdirs();
		Files.writeString(f.toPath(), y);
	}

	public static String readFile(String x) throws IOException {
		File f = fileFor(x);
		if (!f.isFile())
			throw new IOException("file " + x + " does not exist");
		String data = Files.readString(f.toPath());
		while (data.endsWith("\n") || data.endsWith("\r"))
			data = data.substring(0, data.length() - 1);
		return data;
	}

	private static File fileFor(String name) throws IOException {
		if (name.isEmpty() || name.contains("/") || name.contains("\\") || name.equals(".") || name.equals(".."))
			throw new IOException("bad file name \"" + name + "\"");
		return new File(filesDir, name);
	}
}
