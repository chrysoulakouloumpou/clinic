import java.rmi.*;
import java.util.List;

public interface AppointmentServer extends Remote {
    // Εγγραφή νέου χρήστη στο σύστημα
    String registerUser(String username, String password, String fullname,
                        String amka, String phone, String email, String role)
            throws RemoteException;

    // Σύνδεση χρήστη — επιστρέφει τον ρόλο αν τα στοιχεία είναι σωστά
    String login(String username, String password, ClientCallback cb)
            throws RemoteException;

    // Αποσύνδεση — αφαιρεί το callback από τη λίστα
    void logout(String username) throws RemoteException;

    // Διαγραφή χρήστη από το σύστημα
    String deleteUser(String username) throws RemoteException;

    // Καταχώριση νέου γιατρού (μόνο admin)
    String addDoctor(String username, String fullname, String specialty,
                     String department, String phone, String email, double cost)
            throws RemoteException;

    // Προσθήκη χρονοδιαστήματος σε γιατρό (μόνο admin)
    String addSlot(String username, String docId, String date,
                   String startTime, int duration, double cost)
            throws RemoteException;

    // Τροποποίηση χρονοδιαστήματος (μόνο admin)
    String updateSlot(String username, String slotId, String date,
                      String startTime, double cost) throws RemoteException;

    // Διαγραφή/ακύρωση χρονοδιαστήματος — ενεργοποιεί callbacks
    String deleteSlot(String username, String slotId) throws RemoteException;

    // Αναζήτηση διαθέσιμων ραντεβού με φίλτρα (null = αγνοείται)
    List<String> searchSlots(String specialty, String docName, String dateFrom,
                             String dateTo, String department,
                             double minCost, double maxCost)
            throws RemoteException;

    // Κράτηση χρονοδιαστήματος
    String bookSlot(String username, String slotId, String cardNumber)
            throws RemoteException;

    // Ακύρωση κράτησης — ενεργοποιεί waitlist callbacks
    String cancelBooking(String username, String bookingId)
            throws RemoteException;

    // Εγγραφή στη λίστα αναμονής
    String joinWaitlist(String username, String slotId) throws RemoteException;

    // Υποβολή αξιολόγησης γιατρού
    String addReview(String username, String bookingId, int rating, String comment)
            throws RemoteException;

    // Εμφάνιση αξιολογήσεων γιατρού (για admin)
    List<String> getDoctorReviews(String username, String docId)
            throws RemoteException;

    // Εμφάνιση κρατήσεων χρήστη
    List<String> getMyBookings(String username) throws RemoteException;
}
