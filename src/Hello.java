import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

// Entry point.
//
//   java -cp out Hello                      asks for the time slice and the arrival times
//   java -cp out Hello 2 0 1 4              time slice 2, arrival times 0, 1 and 4
//   java -cp out Hello --compact 2 0 1 4    trace without the 40-word memory dumps
//   java -cp out Hello --quiet 2 0 1 4      only program output and the summary table
//
// The values the programs ask for are always read from standard input.
public class Hello {

	static final String[] PROGRAMS = { "Program_1.txt", "Program_2.txt", "Program_3.txt" };

	static final String USAGE = "usage: java -cp out Hello [--compact | --quiet] [timeSlice arrival1 arrival2 arrival3]\n"
			+ "  timeSlice   clock cycles a process runs before the next one gets the processor, at least 1\n"
			+ "  arrivalN    clock cycle in which Program_N.txt arrives, 0 or later\n"
			+ "  --compact   per-cycle trace without the 40-word memory dumps\n"
			+ "  --quiet     no trace: only the prompts, what the programs print and the summary table\n"
			+ "Without the four numbers the program asks for them.";

	public static void main(String[] args) {
		try {
			run(args);
		} catch (IOException e) {
			System.err.println("stopped: " + e.getMessage());
			System.exit(1);
		}
	}

	static void run(String[] args) throws IOException {
		List<String> values = new ArrayList<>();
		for (String a : args) {
			if (a.equals("--quiet") || a.equals("-q") || a.equals("--summary"))
				SystemCalls.quiet = true;
			else if (a.equals("--compact"))
				SystemCalls.dumps = false;
			else if (a.equals("--help") || a.equals("-h")) {
				System.out.println(USAGE);
				return;
			} else if (a.startsWith("--")) {
				System.err.println("unknown option " + a);
				System.err.println(USAGE);
				System.exit(1);
			} else
				values.add(a);
		}

		int[] numbers = new int[1 + PROGRAMS.length];
		if (values.size() == numbers.length) {
			numbers[0] = parse("time slice", values.get(0), 1);
			for (int i = 0; i < PROGRAMS.length; i++)
				numbers[i + 1] = parse("arrival time of " + PROGRAMS[i], values.get(i + 1), 0);
		} else if (values.isEmpty()) {
			numbers[0] = parse("time slice", SystemCalls.readInput(
					"Time slice: how many clock cycles a process runs before the next one gets the processor (1 or more):"), 1);
			for (int i = 0; i < PROGRAMS.length; i++)
				numbers[i + 1] = parse("arrival time of " + PROGRAMS[i], SystemCalls
						.readInput("Arrival time of " + PROGRAMS[i] + ": the clock cycle in which it arrives (0 or later):"), 0);
		} else {
			System.err.println("expected 4 numbers, got " + values.size());
			System.err.println(USAGE);
			System.exit(1);
		}

		Scheduler.reset();
		for (int i = 0; i < PROGRAMS.length; i++)
			Scheduler.addArrival(numbers[i + 1], new Program(PROGRAMS[i]));

		Scheduler S = new Scheduler(numbers[0]);
		S.Scheduling();
	}

	private static int parse(String what, String s, int min) {
		try {
			int n = Integer.parseInt(s.trim());
			if (n >= min)
				return n;
		} catch (NumberFormatException e) {
			// reported below
		}
		System.err.println("the " + what + " must be a whole number, " + min + " or more. Got: \"" + s + "\"");
		System.exit(1);
		return 0;
	}
}
