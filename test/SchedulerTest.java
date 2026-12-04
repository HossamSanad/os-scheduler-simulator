import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.io.StringReader;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

// Scripted runs of the three programs and of a few small programs written by
// the test itself. The expected values were traced by hand.
//
//   javac -d out src/*.java test/*.java
//   java -cp out SchedulerTest
//
// Run it from the project folder, it reads Program_1.txt, Program_2.txt and Program_3.txt.
public class SchedulerTest {

	static int failures = 0;
	static File dir;

	public static void main(String[] args) throws IOException {
		dir = Files.createTempDirectory("scheduler-test").toFile();
		SystemCalls.filesDir = new File(dir, "files").getPath();
		MMU.diskPath = new File(dir, "disk").getPath();
		if (!(args.length > 0 && args[0].equals("-v")))
			SystemCalls.out = new PrintStream(OutputStream.nullOutputStream());
		normalOut = SystemCalls.out;

		sliceTwoArrivals014();
		sliceThreeAllArriveAtZero();
		readBeforeWriteAndIdleGap();
		mutexHandOver();
		summaryFigures();
		traceMarkers();
		quietOutput();
		wokenWithNothingLeft();
		deadlock();

		if (failures > 0) {
			System.out.println(failures + " check(s) FAILED");
			System.exit(1);
		}
		System.out.println("all checks passed");
	}

	// Time slice 2, arrivals 0, 1, 4. Program 3 arrives when memory is full,
	// so there are swaps. Program 2 writes the file that program 3 reads.
	static void sliceTwoArrivals014() throws IOException {
		run(2, new int[] { 0, 1, 4 }, "1", "5", "notes", "hello", "notes");
		check("014 trace", Scheduler.trace, Arrays.asList(
				"0 P1 semWait userInput",
				"1 P1 input",
				"2 P2 semWait userInput", // blocked, P1 holds userInput
				"3 P1 assign a input", // P3 arrives, P2 is swapped out
				"4 P1 input",
				"5 P3 semWait userInput", // blocked
				"6 P1 assign b input",
				"7 P1 semSignal userInput", // wakes P2
				"8 P2 input", // P3 swapped out, P2 swapped in
				"9 P2 assign a input",
				"10 P1 semWait userOutput",
				"11 P1 printFromTo a b",
				"12 P2 input",
				"13 P2 assign b input",
				"14 P1 semSignal userOutput", // P1 finished
				"15 P2 semSignal userInput", // wakes P3
				"16 P2 semWait file",
				"17 P3 input", // P3 swapped in to the block P1 left
				"18 P3 assign a input",
				"19 P2 writeFile a b",
				"20 P2 semSignal file", // P2 finished
				"21 P3 semSignal userInput",
				"22 P3 semWait file",
				"23 P3 readFile a",
				"24 P3 assign b readFile a",
				"25 P3 semSignal file",
				"26 P3 semWait userOutput",
				"27 P3 print b",
				"28 P3 semSignal userOutput"));
		check("014 output", SystemCalls.printed, Arrays.asList("1 2 3 4 5", "hello"));
		check("014 file", Files.readString(new File(SystemCalls.filesDir, "notes").toPath()), "hello");
		check("014 end time", Scheduler.currentTime, 29);
		checkClean("014");
	}

	// Time slice 3, all three arrive at time 0. The third one does not fit,
	// so a process is swapped out before anything runs.
	static void sliceThreeAllArriveAtZero() throws IOException {
		run(3, new int[] { 0, 0, 0 }, "2", "4", "f", "some text", "f");
		check("000 order", order(),
				"P1 P1 P1 P2 P3 P1 P1 P1 P2 P2 P2 P1 P1 P1 P2 P2 P2 P3 P3 P3 P2 P2 P3 P3 P3 P3 P3 P3 P3");
		check("000 output", SystemCalls.printed, Arrays.asList("2 3 4", "some text"));
		check("000 end time", Scheduler.currentTime, 29);
		checkClean("000");
	}

	// Program 3 arrives second and reads a file nobody wrote. Program 2 arrives
	// at time 40, long after the others finished. Ids follow the arrival order,
	// so here P2 is Program_3.txt and P3 is Program_2.txt.
	static void readBeforeWriteAndIdleGap() throws IOException {
		run(2, new int[] { 0, 40, 1 }, "1", "3", "missing", "x", "y");
		check("gap order", order(), "P1 P1 P2 P1 P1 P1 P1 P2 P2 P1 P1 P2 P2 P1 P2 P2 P2 P2 P2 P2"
				+ " P3 P3 P3 P3 P3 P3 P3 P3 P3");
		check("gap first P3 cycle", Scheduler.trace.get(20), "40 P3 semWait userInput");
		check("gap output", SystemCalls.printed, Arrays.asList("1 2 3", ""));
		check("gap file", Files.readString(new File(SystemCalls.filesDir, "x").toPath()), "y");
		check("gap end time", Scheduler.currentTime, 49);
		checkClean("gap");
	}

	static void mutexHandOver() {
		Mutexes.reset();
		check("mutex free", Mutexes.getResource(1, "file"), true);
		check("mutex taken", Mutexes.getResource(2, "file"), false);
		check("mutex wrong owner", Mutexes.releaseResource(2, "file"), false);
		check("mutex release", Mutexes.releaseResource(1, "file"), true);
		check("mutex free again", Mutexes.getResource(2, "file"), true);
		check("mutex owner", Mutexes.owner("file"), 2);
		check("other mutex", Mutexes.owner("userInput"), -1);
		Mutexes.reset();
	}

	// The figures of the summary table for the first scenario.
	static void summaryFigures() throws IOException {
		run(2, new int[] { 0, 1, 4 }, "1", "5", "notes", "hello", "notes");
		check("summary arrivals", figures("arrival"), "0 1 4");
		check("summary finish", figures("finish"), "15 21 29");
		check("summary cycles", figures("cycles"), "9 9 11");
		check("summary blocks", figures("blocks"), "0 1 1");
		check("summary swaps", figures("swaps"), "0 1 1");
		check("summary idle", Scheduler.idleCycles, 0);

		// program 2 arrives at 40, the others are done at 20: 20 idle cycles, no swaps
		run(2, new int[] { 0, 40, 1 }, "1", "3", "missing", "x", "y");
		check("gap arrivals", figures("arrival"), "0 1 40");
		check("gap finish", figures("finish"), "14 20 49");
		check("gap swaps", figures("swaps"), "0 0 0");
		check("gap idle", Scheduler.idleCycles, 20);
	}

	// The trace has one header per clock cycle and one marked line per event.
	static void traceMarkers() throws IOException {
		String text = capture(false, 2, new int[] { 0, 1, 4 }, "1", "5", "notes", "hello", "notes");
		check("trace cycle headers", count(text, "---------------- cycle "), 29);
		check("trace first header", text.contains("---------------- cycle 0 (time 0 to 1) ----------------"), true);
		check("trace arrivals", count(text, ">> ARRIVAL "), 3);
		check("trace blocks", count(text, ">> BLOCK "), 2);
		check("trace unblocks", count(text, ">> UNBLOCK "), 2);
		check("trace swap outs", count(text, ">> SWAP OUT "), 2);
		check("trace swap ins", count(text, ">> SWAP IN "), 2);
		check("trace finishes", count(text, ">> FINISH "), 3);
		check("trace swap line", text.contains(">> SWAP OUT  P2 moved from memory 20..39 to disk"), true);
		check("trace finish line", text.contains(">> FINISH    P1 at time 15"), true);
		check("trace summary row", text.contains("P3       Program_3.txt         4      29          25"), true);
	}

	// --quiet prints the prompts, the program output and the summary, no trace.
	static void quietOutput() throws IOException {
		String text = capture(true, 2, new int[] { 0, 1, 4 }, "1", "5", "notes", "hello", "notes");
		check("quiet no trace", count(text, " cycle ") + count(text, ">> "), 0);
		check("quiet output 1", text.contains("P1 prints: 1 2 3 4 5\n"), true);
		check("quiet output 2", text.contains("P3 prints: hello\n"), true);
		check("quiet end", text.contains("All processes finished at time 29."), true);
		check("quiet summary row", text.contains("P2       Program_2.txt         1      21          20"), true);
	}

	// The only instruction of the second program is a semWait that blocks.
	// When it is woken up it has nothing left to run and must end without
	// using a clock cycle.
	static void wokenWithNothingLeft() throws IOException {
		Program a = program("a.txt", "semWait file", "assign x 1", "assign y 2", "semSignal file");
		Program b = program("b.txt", "semWait file");
		runPrograms(2, new int[] { 0, 1 }, a, b);
		check("woken order", order(), "P1 P1 P2 P1 P1");
		check("woken end time", Scheduler.currentTime, 5);
		check("woken finish", figures("finish"), "5 5");
		check("woken cycles", figures("cycles"), "4 1");
		checkClean("woken");
	}

	// Each process holds the mutex the other one waits for.
	static void deadlock() throws IOException {
		Program a = program("a.txt", "semWait file", "assign x 1", "semWait userOutput", "semSignal file");
		Program b = program("b.txt", "semWait userOutput", "assign x 1", "semWait file", "semSignal userOutput");
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		SystemCalls.out = new PrintStream(bytes);
		SystemCalls.quiet = true;
		try {
			runPrograms(2, new int[] { 0, 0 }, a, b);
		} finally {
			SystemCalls.out = normalOut;
			SystemCalls.quiet = false;
		}
		String text = bytes.toString();
		check("deadlock order", order(), "P1 P1 P2 P2 P1 P2");
		check("deadlock end time", Scheduler.currentTime, 6);
		check("deadlock finish", figures("finish"), "-1 -1");
		check("deadlock message", text.contains("Deadlock: stopped at time 6. [P1, P2] are blocked"), true);
		check("deadlock summary", count(text, " blocked  "), 2);
	}

	static PrintStream normalOut;

	// runs the three programs and returns everything the simulator printed
	static String capture(boolean quiet, int slice, int[] arrivals, String... inputs) throws IOException {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		SystemCalls.out = new PrintStream(bytes);
		SystemCalls.quiet = quiet;
		try {
			run(slice, arrivals, inputs);
		} finally {
			SystemCalls.out = normalOut;
			SystemCalls.quiet = false;
		}
		normalOut.print(bytes);
		return bytes.toString().replace("\r", "");
	}

	static int count(String text, String part) {
		int n = 0;
		for (int i = text.indexOf(part); i != -1; i = text.indexOf(part, i + 1))
			n++;
		return n;
	}

	// one summary figure of every process, in arrival order
	static String figures(String which) {
		List<String> values = new ArrayList<>();
		for (Process p : Scheduler.processes)
			values.add("" + (which.equals("arrival") ? p.arrivalTime
					: which.equals("finish") ? p.finishTime
							: which.equals("cycles") ? p.cyclesRun
									: which.equals("blocks") ? p.timesBlocked : p.timesSwappedOut));
		return String.join(" ", values);
	}

	// writes a small program file into the temporary folder
	static Program program(String name, String... lines) throws IOException {
		File f = new File(dir, name);
		Files.writeString(f.toPath(), String.join("\n", lines) + "\n");
		return new Program(f.getPath());
	}

	static void runPrograms(int slice, int[] arrivals, Program... programs) throws IOException {
		Scheduler.reset();
		SystemCalls.setInput(new StringReader(""));
		for (int i = 0; i < arrivals.length; i++)
			Scheduler.addArrival(arrivals[i], programs[i]);
		new Scheduler(slice).Scheduling();
	}

	static void run(int slice, int[] arrivals, String... inputs) throws IOException {
		Scheduler.reset();
		SystemCalls.setInput(new StringReader(String.join("\n", inputs) + "\n"));
		for (int i = 0; i < arrivals.length; i++)
			Scheduler.addArrival(arrivals[i], new Program(Hello.PROGRAMS[i]));
		new Scheduler(slice).Scheduling();
	}

	// the process that ran in each busy clock cycle
	static String order() {
		List<String> ids = new ArrayList<>();
		for (String t : Scheduler.trace)
			ids.add(t.split(" ")[1]);
		return String.join(" ", ids);
	}

	// after a run memory is empty and nothing is left on disk
	static void checkClean(String name) {
		boolean empty = true;
		for (String w : MMU.memory)
			if (w != null)
				empty = false;
		check(name + " memory empty", empty, true);
		check(name + " disk empty", new File(MMU.diskPath).exists(), false);
	}

	static void check(String name, Object actual, Object expected) {
		if (expected.equals(actual))
			return;
		failures++;
		System.out.println("FAILED " + name);
		System.out.println("  expected: " + expected);
		System.out.println("  actual  : " + actual);
	}
}
