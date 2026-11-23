package rekkt.engine.maps;

/**
 * 
 * @author nlgatewood
 * @Description A way out of a room. If keyId is set, the exit is locked and
 * 				only passable while carrying that key.
 *
 */

public record Exit(String direction, String targetRoomId, String keyId) {
	
	public boolean isLocked() {
		
		return keyId != null;
	}
}
