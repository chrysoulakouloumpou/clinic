import java.rmi.*;
import java.rmi.server.UnicastRemoteObject;

/**
 * Interface που υλοποιεί ο πελάτης για να δέχεται callbacks από τον εξυπηρετητή.
 * Ο εξυπηρετητής καλεί notify() για ειδοποίηση σχετικά με ακυρώσεις ή waitlist.
 */
public interface ClientCallback extends Remote {
    /**
     * Καλείται από τον εξυπηρετητή για να ειδοποιήσει τον πελάτη.
     * @param message Το μήνυμα ειδοποίησης (π.χ. ακύρωση ραντεβού, waitlist)
     */
    void notify(String message) throws RemoteException;

}
