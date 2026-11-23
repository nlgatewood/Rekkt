package rekkt.persistence;

public class StoreException extends Exception {
	
	private static final long serialVersionUID = 1L;
	
	public StoreException(String message, Throwable cause) {
		
		super(message, cause);
	}
}
