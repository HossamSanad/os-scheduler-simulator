public class Process {
	Program program;
	PCB pcb;

	// "assign x input" and "assign x readFile y" take two clock cycles.
	// The first cycle does the system call and keeps its result here,
	// the second cycle stores it in the variable.
	String pendingValue;

	// figures for the summary table at the end of a run
	int arrivalTime;
	int finishTime = -1; // -1 until it finishes
	int cyclesRun; // clock cycles in which it had the processor
	int timesBlocked; // semWait calls that blocked it
	int timesSwappedOut; // times it was moved to disk

	public Process(Program program, PCB pcb) {
		this.program = program;
		this.pcb = pcb;
	}

	public String toString() {
		return "P" + pcb.id;
	}
}
