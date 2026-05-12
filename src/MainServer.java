import java.rmi.*;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;

public class MainServer {
    public static void main(String[] args) {
        try {
            // Δημιουργία του αντικειμένου εξυπηρετητή
            AppointmentServerImpl server = new AppointmentServerImpl();

            // Δημιουργία RMI registry στη θύρα 1099
            Registry registry = LocateRegistry.createRegistry(1099);

            // Εγγραφή του εξυπηρετητή με το όνομα "AppointmentServer"
            Naming.rebind("//localhost/AppointmentServer", server);

            System.out.println("[SERVER 1] Εκκίνηση στη θύρα 1099...");
            System.out.println("[SERVER 1] Έτοιμος για συνδέσεις πελατών.");

        } catch (Exception e) {
            System.err.println("[SERVER 1] Σφάλμα εκκίνησης: " + e.getMessage());
            e.printStackTrace();
        }
    }
}
