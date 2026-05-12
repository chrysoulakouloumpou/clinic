import java.rmi.*;
import java.rmi.server.UnicastRemoteObject;
import java.util.*;
import java.io.*;
import java.net.Socket;

public class AppointmentServerImpl extends UnicastRemoteObject implements AppointmentServer {
    // Αντιστοίχηση username -> ClientCallback για ειδοποιήσεις
    private final Map<String, ClientCallback> connectedClients =
            Collections.synchronizedMap(new HashMap<>());

    // Αντιστοίχηση username -> ρόλος (admin/patient)
    private final Map<String, String> userRoles =
            Collections.synchronizedMap(new HashMap<>());

    // Διεύθυνση και θύρα 2ου εξυπηρετητή
    private static final String DB_HOST = "localhost";
    private static final int DB_PORT = 6000;

    public AppointmentServerImpl() throws RemoteException {
        super();
    }

// ─── Αποστολή εντολής στον 2ο εξυπηρετητή μέσω Socket ───────────────

    /**
     * Δημιουργεί σύνδεση με τον 2ο εξυπηρετητή, στέλνει μία εντολή
     * και επιστρέφει τη λίστα γραμμών της απόκρισης.
     */
    private List<String> sendToDatabase(String command) throws IOException {
        List<String> response = new ArrayList<>();
        // Κάθε φορά ανοίγουμε νέο socket — απλό και αξιόπιστο
        try (Socket sock = new Socket(DB_HOST, DB_PORT);
             BufferedReader in = new BufferedReader(
                     new InputStreamReader(sock.getInputStream()));
             PrintWriter out = new PrintWriter(
                     sock.getOutputStream(), true)) {

            out.println(command); // Αποστολή εντολής

            String line;
            while ((line = in.readLine()) != null) {
                if (line.equals("END")) break;
                response.add(line);
            }
        }
        return response;
    }

    // ─── Login ────────────────────────────────────────────────────────────
    @Override
    public String login(String username, String password, ClientCallback cb)
            throws RemoteException {
        try {
            List<String> resp = sendToDatabase("LOGIN|" + username + "|" + password);
            if (resp.isEmpty() || resp.get(0).startsWith("ERROR"))
                return "ERROR: Λάθος στοιχεία σύνδεσης.";

            // Απόκριση: OK|role
            String role = resp.get(0).split("\\|")[1];

            // Καταχώριση callback και ρόλου
            connectedClients.put(username, cb);
            userRoles.put(username, role);

            System.out.println("[+] Σύνδεση: " + username + " (" + role + ")");
            return "OK|" + role;

        } catch (IOException e) {
            throw new RemoteException("Σφάλμα επικοινωνίας με βάση δεδομένων.", e);
        }
    }

    // ─── Logout ───────────────────────────────────────────────────────────
    @Override
    public void logout(String username) throws RemoteException {
        connectedClients.remove(username);
        userRoles.remove(username);
        System.out.println("[-] Αποσύνδεση: " + username);
    }

    // ─── Register User ────────────────────────────────────────────────────
    @Override
    public String registerUser(String username, String password, String fullname,
                               String amka, String phone, String email, String role)
            throws RemoteException {
        try {
            String cmd = "REGISTER_USER|" + username + "|" + password + "|"
                    + fullname + "|" + amka + "|" + phone + "|"
                    + email + "|" + role;
            List<String> resp = sendToDatabase(cmd);
            return resp.isEmpty() ? "ERROR" : resp.get(0);
        } catch (IOException e) {
            throw new RemoteException("Σφάλμα επικοινωνίας.", e);
        }
    }

    // ─── Delete Slot (με callback σε επηρεαζόμενους ασθενείς) ─────────────
    @Override
    public String deleteSlot(String username, String slotId) throws RemoteException {
        // Έλεγχος δικαιωμάτων — μόνο admin
        if (!"admin".equals(userRoles.get(username)))
            return "ERROR: Δεν έχετε δικαίωμα.";

        try {
            List<String> resp = sendToDatabase("DELETE_SLOT|" + slotId);
            if (resp.isEmpty() || resp.get(0).startsWith("ERROR"))
                return resp.isEmpty() ? "ERROR" : resp.get(0);

            // Ο 2ος εξυπηρετητής επιστρέφει τα usernames των επηρεαζόμενων
            // Format: OK|user1,user2,...
            String[] parts = resp.get(0).split("\\|");
            if (parts.length > 1 && !parts[1].isEmpty()) {
                String[] affected = parts[1].split(",");
                for (String affectedUser : affected) {
                    notifyUser(affectedUser,
                            "[ΕΙΔΟΠΟΙΗΣΗ] Το ραντεβού σας στις " + slotId +
                                    " ακυρώθηκε. Παρακαλούμε κλείστε νέο ραντεβού.");
                }
            }
            return "OK";

        } catch (IOException e) {
            throw new RemoteException("Σφάλμα επικοινωνίας.", e);
        }
    }

    // ─── Cancel Booking (με waitlist callback) ────────────────────────────
    @Override
    public String cancelBooking(String username, String bookingId)
            throws RemoteException {
        try {
            List<String> resp = sendToDatabase("CANCEL_BOOKING|" + bookingId
                    + "|" + username);
            if (resp.isEmpty() || resp.get(0).startsWith("ERROR"))
                return resp.isEmpty() ? "ERROR" : resp.get(0);

            // Απόκριση: OK|slotId
            String slotId = resp.get(0).split("\\|")[1];

            // Εύρεση πρώτου συνδεδεμένου χρήστη στη λίστα αναμονής
            List<String> waitlist = sendToDatabase("GET_WAITLIST|" + slotId);
            if (waitlist.size() > 1) { // πρώτη γραμμή = OK
                for (int i = 1; i < waitlist.size(); i++) {
                    String waitUser = waitlist.get(i);
                    if (connectedClients.containsKey(waitUser)) {
                        notifyUser(waitUser,
                                "[ΕΙΔΟΠΟΙΗΣΗ] Διατίθεται θέση για ραντεβού " +
                                        slotId + "! Συνδεθείτε για να ολοκληρώσετε.");
                        break; // ειδοποιούμε μόνο τον πρώτο συνδεδεμένο
                    }
                }
            }
            return "OK";

        } catch (IOException e) {
            throw new RemoteException("Σφάλμα επικοινωνίας.", e);
        }
    }

// ─── Αποστολή callback σε χρήστη ─────────────────────────────────────

    /**
     * Καλεί τη notify() του ClientCallback του χρήστη αν είναι συνδεδεμένος.
     * Αν ο χρήστης έχει αποσυνδεθεί, αφαιρεί το callback του.
     */
    private void notifyUser(String username, String message) {
        ClientCallback cb = connectedClients.get(username);
        if (cb != null) {
            try {
                cb.notify(message);
            } catch (RemoteException e) {
                // Ο χρήστης αποσυνδέθηκε — αφαιρούμε το callback
                connectedClients.remove(username);
                System.out.println("[!] Αποσύνδεση callback: " + username);
            }
        }
    }

    // ─── Search Slots ─────────────────────────────────────────────────────
    @Override
    public List<String> searchSlots(String specialty, String docName,
                                    String dateFrom, String dateTo,
                                    String department, double minCost,
                                    double maxCost) throws RemoteException {
        try {
            String cmd = "SEARCH_SLOTS" + "|" + nvl(specialty) + "|" + nvl(docName)
                    + "|" + nvl(dateFrom) + "|" + nvl(dateTo) + "|" + nvl(department)
                    + "|" + minCost + "|" + maxCost;

            List<String> resp = sendToDatabase(cmd);
            // Διόρθωση: new ArrayList<>(...) για να είναι Serializable
            if (!resp.isEmpty() && resp.get(0).equals("OK"))
                return new ArrayList<>(resp.subList(1, resp.size()));
            return Collections.emptyList();
        } catch (IOException e) {
            throw new RemoteException("Σφάλμα επικοινωνίας.", e);
        }
    }
    // Βοηθητική μέθοδος: null ή κενή τιμή → "*" (wildcard)
    private String nvl(String s) {
        return (s == null || s.isBlank()) ? "*" : s;
    }

// Οι υπόλοιπες μέθοδοι (addDoctor, addSlot, bookSlot, κλπ.)
// ακολουθούν το ίδιο μοτίβο: έλεγχος ρόλου -> sendToDatabase -> επιστροφή

    @Override
    public List<String> getMyBookings(String username) throws RemoteException {
        try {
            List<String> resp = sendToDatabase("GET_BOOKINGS|" + username);
            if (!resp.isEmpty() && resp.get(0).equals("OK"))
                return new ArrayList<>(resp.subList(1, resp.size()));
            return Collections.emptyList();
        } catch (IOException e) {
            throw new RemoteException("Σφάλμα επικοινωνίας.", e);
        }
    }

    @Override
    public String addDoctor(String username, String fullname, String specialty,
                            String department, String phone, String email, double cost)
            throws RemoteException {
        if (!"admin".equals(userRoles.get(username)))
            return "ERROR: Δεν έχετε δικαίωμα.";
        try {
            String cmd = "ADD_DOCTOR|" + fullname + "|" + specialty + "|" + department +
                    "|" + phone + "|" + email + "|" + cost;
            List<String> resp = sendToDatabase(cmd);
            return resp.isEmpty() ? "ERROR" : resp.get(0);
        } catch (IOException e) {
            throw new RemoteException("Σφάλμα επικοινωνίας.", e);
        }
    }

    // ─── Προσθήκη χρονοδιαστήματος (μόνο admin) ──────────────────────────
    @Override
    public String addSlot(String username, String docId, String date, String startTime, int duration, double cost) throws RemoteException {
        if (!"admin".equals(userRoles.get(username))) return "ERROR: Μόνο ο διαχειριστής.";
        try {
            String cmd = "ADD_SLOT|" + docId + "|" + date + "|" + startTime + "|" + duration + "|" + cost;
            List<String> resp = sendToDatabase(cmd);
            return resp.isEmpty() ? "ERROR" : resp.get(0);
        } catch (IOException e) {
            throw new RemoteException("Σφάλμα επικοινωνίας.", e);
        }
    }

    // ─── Τροποποίηση χρονοδιαστήματος (μόνο admin) ──────────────────────
    @Override
    public String updateSlot(String username, String slotId, String date, String startTime, double cost) throws RemoteException {
        if (!"admin".equals(userRoles.get(username))) return "ERROR: Μόνο ο διαχειριστής.";
        try {
            String cmd = "UPDATE_SLOT|" + slotId + "|" + date + "|" + startTime + "|" + cost;
            List<String> resp = sendToDatabase(cmd);
            return resp.isEmpty() ? "ERROR" : resp.get(0);
        } catch (IOException e) {
            throw new RemoteException("Σφάλμα επικοινωνίας.", e);
        }
    }

    // ─── Κράτηση χρονοδιαστήματος ─────────────────────────────────────────
    @Override
    public String bookSlot(String username, String slotId, String cardNumber) throws RemoteException {
        try {
            String cmd = "BOOK_SLOT|" + username + "|" + slotId + "|" + cardNumber;
            List<String> resp = sendToDatabase(cmd);
            return resp.isEmpty() ? "ERROR" : resp.get(0);
        } catch (IOException e) {
            throw new RemoteException("Σφάλμα επικοινωνίας.", e);
        }
    }

    // ─── Εγγραφή στη λίστα αναμονής ──────────────────────────────────────
    @Override
    public String joinWaitlist(String username, String slotId) throws RemoteException {
        try {
            String cmd = "JOIN_WAITLIST|" + username + "|" + slotId;
            List<String> resp = sendToDatabase(cmd);
            return resp.isEmpty() ? "ERROR" : resp.get(0);
        } catch (IOException e) {
            throw new RemoteException("Σφάλμα επικοινωνίας.", e);
        }
    }

    // ─── Υποβολή αξιολόγησης γιατρού ─────────────────────────────────────
    @Override
    public String addReview(String username, String bookingId, int rating, String comment) throws RemoteException {
        try {
            String cmd = "ADD_REVIEW|" + username + "|" + bookingId + "|" + rating + "|" + comment;
            List<String> resp = sendToDatabase(cmd);
            return resp.isEmpty() ? "ERROR" : resp.get(0);
        } catch (IOException e) {
            throw new RemoteException("Σφάλμα επικοινωνίας.", e);
        }
    }

    // ─── Εμφάνιση αξιολογήσεων (για admin) ───────────────────────────────
    @Override
    public List<String> getDoctorReviews(String username, String docId) throws RemoteException {
        if (!"admin".equals(userRoles.get(username))) return Collections.emptyList();
        try {
            List<String> resp = sendToDatabase("GET_REVIEWS|" + docId);
            return (resp.size() > 0 && resp.get(0).equals("OK")) ? new ArrayList<>(resp.subList(1, resp.size())) : Collections.emptyList();
        } catch (IOException e) { throw new RemoteException("Σφάλμα επικοινωνίας.", e); }
    }

    // ─── Delete User ──────────────────────────────────────────────────────
    @Override
    public String deleteUser(String username) throws RemoteException {
        try {
            // Στέλνουμε την εντολή στον 2ο εξυπηρετητή (DataStore)
            List<String> resp = sendToDatabase("DELETE_USER|" + username);

            // Αν η απάντηση είναι επιτυχής, αφαιρούμε τον χρήστη και από τις τοπικές δομές (αν υπάρχουν)
            if (!resp.isEmpty() && resp.get(0).startsWith("OK")) {
                connectedClients.remove(username);
                userRoles.remove(username);
                return "OK";
            }
            return resp.isEmpty() ? "ERROR" : resp.get(0);

        } catch (IOException e) {
            throw new RemoteException("Σφάλμα επικοινωνίας με τη βάση κατά τη διαγραφή.", e);
        }
    }

}