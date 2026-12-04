// Process control block. A copy of it is kept in the first five words of the
// process's memory block (see MMU).
public class PCB {
	static int a = 0; // last id handed out

	int id;
	State state;
	int pcCounter; // memory index of the next instruction
	int start; // first memory index of the block
	int end; // last memory index of the block

	public PCB(State state, int pcCounter) {
		this.id = ++a;
		this.state = state;
		this.pcCounter = pcCounter;
	}

	public static void reset() {
		a = 0;
	}
}
