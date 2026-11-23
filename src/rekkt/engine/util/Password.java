package rekkt.engine.util;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 *
 * @author nlgatewood
 * @Description PBKDF2 password hashing. Stored as pbkdf2$iterations$salt$hash
 *
 */

public final class Password {

	private static final int ITERATIONS = 100_000;
	private static final SecureRandom RANDOM = new SecureRandom();

	private Password() {}

	public static String hash(String password) {

		byte[] salt = new byte[16];
		RANDOM.nextBytes(salt);
		byte[] hash = derive(password, salt, ITERATIONS);

		return "pbkdf2$" + ITERATIONS + "$" + Base64.getEncoder().encodeToString(salt) + "$" + Base64.getEncoder().encodeToString(hash);
	}

	public static boolean verify(String password, String stored) {

		try {
			String[] parts = stored.split("\\$");

			if(parts.length != 4 || !parts[0].equals("pbkdf2")) {
				return false;
			}

			int iterations = Integer.parseInt(parts[1]);
			byte[] salt = Base64.getDecoder().decode(parts[2]);
			byte[] expected = Base64.getDecoder().decode(parts[3]);

			return MessageDigest.isEqual(expected, derive(password, salt, iterations));
		}
		catch(RuntimeException e) {
			return false;
		}
	}

	private static byte[] derive(String password, byte[] salt, int iterations) {

		try {
			PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, iterations, 256);
			return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
		}
		catch(Exception e) {
			throw new IllegalStateException("PBKDF2 unavailable", e);
		}
	}
}
