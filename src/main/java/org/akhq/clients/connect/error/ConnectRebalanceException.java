package org.akhq.clients.connect.error;

public class ConnectRebalanceException extends ConnectRestException {
    public ConnectRebalanceException(String message, Throwable cause) {
        super(500, message, cause);
    }
}
