import java.io.IOException;
import java.util.*;

/**
 * Round-robin scheduler and instruction interpreter.
 *
 * Time is counted in clock cycles. Cycle t runs from time t to time t+1 and
 * executes one instruction of one process. A process keeps the processor for
 * at most one time slice, then goes to the back of the ready queue.
 *
 * The order of things at the end of a cycle matters and is fixed:
 * 1. the process that ran finishes, blocks or stays,
 * 2. programs whose arrival time is now reached are admitted,
 * 3. the process whose slice ended is put in the ready queue.
 * So an arrival goes in front of the process that was just preempted.
 */
public class Scheduler {
	static int currentTime = 0;
	private static Queue<Process> Ready = new LinkedList<>();
	private static Queue<Process> generalBlocked = new LinkedList<>();
	private static Queue<Process> inputBlocked = new LinkedList<>();
	private static Queue<Process> fileBlocked = new LinkedList<>();
	private static Queue<Process> outputBlocked = new LinkedList<>();

	// arrival time -> programs that arrive then, in the order they were added
	public static TreeMap<Integer, List<Program>> arrival = new TreeMap<>();

	// one entry per clock cycle: "<time> P<id> <what was executed>" (used by the tests)
	static List<String> trace = new ArrayList<>();

	// every process created in this run, in arrival order (for the summary table)
	static List<Process> processes = new ArrayList<>();

	// clock cycles in which nothing ran because no process had arrived yet
	static int idleCycles = 0;

	private int maxTime; // the time slice

	public Scheduler(int maxTime) {
		this.maxTime = maxTime;
	}

	public static void addArrival(int time, Program p) {
		arrival.computeIfAbsent(time, k -> new ArrayList<>()).add(p);
	}

	// Back to the state of a fresh start, so several runs can be done in one JVM.
	public static void reset() {
		currentTime = 0;
		Ready.clear();
		generalBlocked.clear();
		inputBlocked.clear();
		fileBlocked.clear();
		outputBlocked.clear();
		arrival.clear();
		trace.clear();
		processes.clear();
		idleCycles = 0;
		PCB.reset();
		Mutexes.reset();
		MMU.reset();
		SystemCalls.reset();
	}

	public void Scheduling() throws IOException {
		SystemCalls.trace("================ start: time slice " + maxTime + " ================");
		if (admitArrivals(null))
			MMU.printMemory();
		while ((!arrival.isEmpty()) || (!Ready.isEmpty())) {
			if (!Ready.isEmpty())
				this.executeProcess();
			else {
				// Nothing is ready but a program still has to arrive: the clock runs on.
				// Blocked processes cannot be the reason, only a semSignal wakes them.
				header();
				SystemCalls.field("running", "nothing, waiting for the next arrival");
				currentTime++;
				idleCycles++;
				if (admitArrivals(null))
					MMU.printMemory();
			}
		}
		SystemCalls.trace("================ end ================");
		if (generalBlocked.isEmpty())
			SystemCalls.out.println("All processes finished at time " + currentTime + ".");
		else
			// The ready queue is empty and every process left is waiting for a mutex.
			// Nobody can signal, so the run can never continue.
			SystemCalls.out.println("Deadlock: stopped at time " + currentTime + ". " + generalBlocked
					+ " are blocked and no process is left to wake them.");
		printSummary();
	}

	private static void header() {
		// A cycle starts at time t and ends at t+1. Arrivals and a finish are
		// stamped with the end time, so both times are shown.
		SystemCalls.trace("---------------- cycle " + currentTime + " (time " + currentTime + " to " + (currentTime + 1)
				+ ") ----------------");
	}

	/**
	 * One row per process. Finish is the time at the end of its last cycle,
	 * turnaround is finish minus arrival, waiting is turnaround minus the
	 * cycles it ran. Swaps counts how often it was moved to disk.
	 */
	public static void printSummary() {
		java.io.PrintStream out = SystemCalls.out;
		out.println();
		out.println("Summary");
		String format = "  %-8s %-14s %8s %7s %11s %7s %8s %7s %6s";
		out.println(String.format(format, "process", "program", "arrival", "finish", "turnaround", "cycles", "waiting",
				"blocks", "swaps"));
		int busy = 0;
		for (Process p : processes) {
			boolean done = p.finishTime >= 0;
			String turnaround = done ? (p.finishTime - p.arrivalTime) + "" : "-";
			String waiting = done ? (p.finishTime - p.arrivalTime - p.cyclesRun) + "" : "-";
			out.println(String.format(format, p, p.program.name, p.arrivalTime, done ? p.finishTime + "" : "blocked",
					turnaround, p.cyclesRun, waiting, p.timesBlocked, p.timesSwappedOut));
			busy += p.cyclesRun;
		}
		out.println("  clock cycles: " + currentTime + " (" + busy + " busy, " + idleCycles + " idle)");
	}

	// Runs the process at the head of the ready queue until its time slice
	// ends, it blocks or it finishes. One instruction per clock cycle.
	public void executeProcess() throws IOException {

		Process current = Ready.remove();
		header();
		boolean layoutChanged = false;
		if (!MMU.inMemory(current.pcb.id)) {
			// Instructions are executed from memory, so a process on disk has to
			// come back first. This costs no clock cycle in the simulation.
			SystemCalls.field("chosen", current + ", but it is on disk");
			makeRoom(current);
			MMU.swapIn(current.pcb);
			layoutChanged = true;
		}
		current.pcb.state = State.RUNNING;
		MMU.writePCB(current.pcb);
		if (layoutChanged)
			MMU.printMemory();

		if (!hasInstruction(current)) {
			// Its last instruction was a semWait that blocked. It was woken up
			// with nothing left to run, so it ends here without using a cycle.
			finish(current);
			printQueues();
			MMU.printSummary();
			return;
		}

		int c = this.maxTime;
		boolean first = true;
		while (true) {
			if (!first)
				header();
			first = false;
			SystemCalls.field("running", current + " (" + current.program.name + ")");

			String instruction = MMU.memory[current.pcb.pcCounter];
			String step = execute(current, instruction);
			trace.add(currentTime + " " + current + " " + step);

			currentTime++;
			c--;
			current.cyclesRun++;

			boolean blocked = current.pcb.state != State.RUNNING;
			boolean finished = !blocked && current.pendingValue == null && !hasInstruction(current);
			if (finished) {
				finish(current);
			} else if (!blocked && c == 0) {
				current.pcb.state = State.READY;
			}
			if (!finished)
				MMU.writePCB(current.pcb);

			// New arrivals enter the ready queue before the process that just used its slice.
			layoutChanged = admitArrivals(finished || blocked ? null : current);
			if (!finished && !blocked && c == 0)
				Ready.add(current);

			printQueues();
			MMU.printSummary();
			if (layoutChanged)
				MMU.printMemory();

			if (finished || blocked || c == 0)
				break;
		}
	}

	// True if the program counter still points at an instruction of the process.
	private static boolean hasInstruction(Process p) {
		return p.pcb.pcCounter < p.pcb.start + MMU.VAR_OFFSET && MMU.memory[p.pcb.pcCounter] != null;
	}

	private static void finish(Process p) {
		p.pcb.state = State.FINISHED;
		p.finishTime = currentTime;
		MMU.free(p.pcb);
		SystemCalls.event("FINISH", p + " at time " + currentTime + ", its memory block is free again");
	}

	// Executes one clock cycle of the instruction and moves the program counter.
	// Returns a short description of what was done.
	private String execute(Process current, String instruction) throws IOException {
		PCB pcb = current.pcb;
		StringTokenizer pointer = new StringTokenizer(instruction);
		String firstPart = pointer.nextToken();
		String[] rest = new String[pointer.countTokens()];
		for (int i = 0; i < rest.length; i++)
			rest[i] = pointer.nextToken();
		String step = instruction;

		if (firstPart.equals("assign") && rest.length >= 2 && current.pendingValue == null
				&& (rest[1].equals("input") || rest[1].equals("readFile"))) {
			// first cycle of a two cycle assign: only the system call
			if (rest[1].equals("input")) {
				step = "input";
				SystemCalls.field("instruction", "input   (first cycle of \"" + instruction + "\")");
				current.pendingValue = SystemCalls.readInput(
						(SystemCalls.quiet ? "" : "  ") + current + " asks for a value (\"" + instruction + "\"):");
				SystemCalls.field("value read", current.pendingValue);
			} else {
				String name = rest.length > 2 ? valueOf(pcb, rest[2]) : "";
				step = "readFile " + (rest.length > 2 ? rest[2] : "");
				SystemCalls.field("instruction", step + "   (first cycle of \"" + instruction + "\")");
				try {
					current.pendingValue = SystemCalls.readFile(name);
					SystemCalls.field("file read", name);
				} catch (IOException e) {
					error(current, e.getMessage());
					current.pendingValue = "";
				}
			}
			return step; // the program counter stays on the assign
		}

		SystemCalls.field("instruction", instruction);

		if (firstPart.equals("semWait") && rest.length == 1 && Mutexes.isResource(rest[0])) {
			String resource = rest[0];
			if (!Mutexes.getResource(pcb.id, resource)) {
				generalBlocked.add(current);
				current.timesBlocked++;
				if (resource.equals("userInput")) {
					inputBlocked.add(current);
					pcb.state = State.BLOCKEDINPUT;
				}
				if (resource.equals("file")) {
					fileBlocked.add(current);
					pcb.state = State.BLOCKEDFILE;
				}
				if (resource.equals("userOutput")) {
					outputBlocked.add(current);
					pcb.state = State.BLOCKEDOUTPUT;
				}
				SystemCalls.event("BLOCK", current + " waits for " + resource + ", held by P" + Mutexes.owner(resource));
				// The process continues after the semWait when it is woken up:
				// semSignal hands the mutex over to it.
			}
		}

		else if (firstPart.equals("semSignal") && rest.length == 1 && Mutexes.isResource(rest[0])) {
			String resource = rest[0];
			if (Mutexes.releaseResource(pcb.id, resource)) {
				Queue<Process> queue = resource.equals("userInput") ? inputBlocked
						: resource.equals("file") ? fileBlocked : outputBlocked;
				if (!queue.isEmpty()) {
					Process tempo = queue.remove();
					generalBlocked.remove(tempo);
					Mutexes.getResource(tempo.pcb.id, resource);
					tempo.pcb.state = State.READY;
					MMU.writePCB(tempo.pcb);
					Ready.add(tempo);
					SystemCalls.event("UNBLOCK", tempo + " now holds " + resource + " and is ready");
				}
			} else
				error(current, "it does not hold " + resource);
		}

		else if (firstPart.equals("assign") && rest.length >= 2) {
			String value;
			if (current.pendingValue != null) {
				value = current.pendingValue; // second cycle of "assign x input" / "assign x readFile y"
				current.pendingValue = null;
			} else
				value = valueOf(pcb, rest[1]);
			if (!MMU.setVariable(pcb, rest[0], value))
				error(current, "no room for variable " + rest[0] + ", a process can have " + MMU.MAX_VARIABLES);
		}

		else if (firstPart.equals("printFromTo") && rest.length == 2) {
			try {
				int start = Integer.parseInt(valueOf(pcb, rest[0]));
				int end = Integer.parseInt(valueOf(pcb, rest[1]));
				SystemCalls.printFromTo(current + "", start, end);
			} catch (NumberFormatException e) {
				error(current, "printFromTo needs two whole numbers, got \"" + valueOf(pcb, rest[0]) + "\" and \""
						+ valueOf(pcb, rest[1]) + "\"");
			}
		}

		else if (firstPart.equals("print") && rest.length == 1) {
			SystemCalls.print(current + "", valueOf(pcb, rest[0]));
		}

		else if (firstPart.equals("writeFile") && rest.length == 2) {
			String fileName = valueOf(pcb, rest[0]);
			try {
				SystemCalls.writeFile(fileName, valueOf(pcb, rest[1]));
				SystemCalls.field("file written", fileName);
			} catch (IOException e) {
				error(current, e.getMessage());
			}
		}

		else if (firstPart.equals("readFile") && rest.length == 1) {
			// a readFile on its own reads the file and drops the text
			try {
				SystemCalls.readFile(valueOf(pcb, rest[0]));
			} catch (IOException e) {
				error(current, e.getMessage());
			}
		}

		else
			error(current, "unknown instruction");

		pcb.pcCounter++;
		return step;
	}

	// An operand is the name of a variable of the process, or else a literal.
	private static String valueOf(PCB pcb, String operand) {
		String value = MMU.getVariable(pcb, operand);
		return value != null ? value : operand;
	}

	private static void error(Process p, String message) {
		// shown in quiet mode too, a program error should not go unnoticed
		if (SystemCalls.quiet)
			SystemCalls.out.println(p + " error: " + message);
		else
			SystemCalls.event("ERROR", p + ": " + message);
	}

	// Creates the processes whose arrival time has come. Returns true if any arrived.
	private static boolean admitArrivals(Process running) throws IOException {
		boolean any = false;
		while ((!arrival.isEmpty()) && arrival.firstKey() <= currentTime) {
			for (Program x : arrival.pollFirstEntry().getValue()) {
				PCB r = new PCB(State.READY, 0);
				Process y = new Process(x, r);
				y.arrivalTime = currentTime;
				processes.add(y);
				SystemCalls.event("ARRIVAL", y + " (" + x.name + ") at time " + currentTime);
				makeRoom(running);
				MMU.addToMemory(x, r);
				Ready.add(y);
				any = true;
			}
		}
		return any;
	}

	// If both blocks are in use, swaps one process out. The running process is
	// never chosen. A blocked process goes first (the one blocked last),
	// otherwise the process that is last in the ready queue. These are the
	// processes that will need their memory again the latest, so the fewest
	// swaps follow.
	private static void makeRoom(Process running) throws IOException {
		if (MMU.freeBlock() != -1)
			return;
		Process victim = null;
		for (Process p : generalBlocked)
			if (p != running && MMU.inMemory(p.pcb.id))
				victim = p;
		if (victim == null)
			for (Process p : Ready)
				if (p != running && MMU.inMemory(p.pcb.id))
					victim = p;
		if (victim == null)
			throw new IllegalStateException("memory is full and nothing can be swapped out");
		victim.timesSwappedOut++;
		MMU.swapOut(victim.pcb);
	}

	private static void printQueues() {
		SystemCalls.field("ready queue", Ready + "");
		SystemCalls.field("blocked", generalBlocked + "   waiting for userInput " + inputBlocked + "  userOutput "
				+ outputBlocked + "  file " + fileBlocked);
	}
}
