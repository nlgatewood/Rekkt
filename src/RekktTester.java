/**
 * Convenience launcher for running inside Eclipse: plays locally in the console.
 * For the multiplayer server, run rekkt.Main with the argument "server".
 */
public class RekktTester {

	public static void main(String[] args) throws Exception {

		rekkt.Main.main(new String[] { "local" });
	}
}
