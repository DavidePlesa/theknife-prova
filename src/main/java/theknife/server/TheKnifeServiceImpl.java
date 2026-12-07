package theknife.server;

import theknife.common.*;
import theknife.server.GeoTheKnife;

import java.io.IOException;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class TheKnifeServiceImpl implements TheKnifeService {

    private DBManager dbManager;
    private UtenteDAO utenteDAO;
    private RistoranteDAO ristoranteDAO;
    private RecensioneDAO recensioneDAO;

    // Coordinate del domicilio già calcolate: Nominatim si chiama una volta per
    // utente, non a ogni ricerca
    // Aggiungi questo campo accanto a coordinateUtenti in TheKnifeServiceImpl.java
    private final static Map<Integer, double[]> coordinateUtenti = new ConcurrentHashMap<>();
    private final static Map<String, double[]> coordinateCitta = new ConcurrentHashMap<>();

    private double[] coordinateGuest;

    private synchronized void setCoordinateGuest(double[] coord) {
        this.coordinateGuest = coord;
    }

    private synchronized double[] getCoordinateGuest() {
        return this.coordinateGuest;
    }

    public TheKnifeServiceImpl() {
        this.dbManager = new DBManager();
        this.utenteDAO = new UtenteDAO(dbManager);
        this.ristoranteDAO = new RistoranteDAO(dbManager);
        this.recensioneDAO = new RecensioneDAO(dbManager);
    }

    @Override
    public Utente login(String username, String passwordCifrata) throws RemoteException {
        setCoordinateGuest(null);
        return utenteDAO.autentica(username, passwordCifrata);
    }

    @Override
    public boolean registrazione(String nome, String cognome, String username, String passwordCifrata,
            String luogoDomicilio, String ruolo) throws RemoteException {
        try {
            return utenteDAO.registra(nome, cognome, username, passwordCifrata, luogoDomicilio, ruolo);
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    @Override
    public List<Ristorante> cercaRistorante(String citta, String cucina, Integer fasciaPrezzo, Boolean delivery,
            Boolean prenotazione, Integer stelleMin, Integer idUtente, Integer raggioKm, int pagina)
            throws RemoteException {
        try {
            Double lat = null;
            Double lon = null;
            String filtroCitta = null;

            if (citta != null && !citta.isBlank()) {
                // Mutua esclusione: usa le coordinate della città e ignora domicilio/guest
                double[] coord = coordinatePerCitta(citta);
                if (coord != null) {
                    lat = coord[0];
                    lon = coord[1];
                } else {
                    // Fallback testuale se Nominatim non trova la città
                    filtroCitta = citta;
                }
            } else {
                double[] coord = (idUtente != null)
                        ? coordinateDomicilio(idUtente)
                        : getCoordinateGuest();
                if (coord != null) {
                    lat = coord[0];
                    lon = coord[1];
                }
            }

            return ristoranteDAO.cerca(filtroCitta, cucina, fasciaPrezzo, delivery, prenotazione, stelleMin,
                    lat, lon, raggioKm, pagina);
        } catch (Exception e) {
            e.printStackTrace();
            return List.of();
        }
    }

    private double[] coordinatePerCitta(String citta) {
        String chiave = citta.trim().toLowerCase();
        double[] coord = coordinateCitta.get(chiave);
        if (coord == null) {
            try {
                float[] f = GeoTheKnife.getLatitudineLongitudine(citta.trim());
                if (f != null) {
                    coord = new double[] { f[0], f[1] };
                    coordinateCitta.put(chiave, coord);
                }
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
        return coord;
    }

    // null se l'utente non ha un domicilio o Nominatim non lo trova/non risponde:
    // in quel caso la ricerca non applica il filtro di distanza
    private double[] coordinateDomicilio(int idUtente) throws SQLException {
        double[] coord = coordinateUtenti.get(idUtente);
        if (coord == null) {
            String indirizzo = utenteDAO.getIndirizzo(idUtente);
            if (indirizzo == null || indirizzo.isBlank()) {
                return null;
            }
            try {
                float[] f = GeoTheKnife.getLatitudineLongitudine(indirizzo);
                if (f != null) {
                    coord = new double[] { f[0], f[1] };
                    coordinateUtenti.put(idUtente, coord);
                }
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
        return coord;
    }

    @Override
    public List<String> elencoCitta() throws RemoteException {
        try {
            return ristoranteDAO.elencoCitta();
        } catch (Exception e) {
            e.printStackTrace();
            return List.of();
        }
    }

    @Override
    public Ristorante visualizzaRistorante(int idRistorante) throws RemoteException {
        try {
            return ristoranteDAO.findById(idRistorante);
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }

    @Override
    public List<Recensione> visualizzaRecensioni(int idRistorante) throws RemoteException {
        try {
            return recensioneDAO.findByRistorante(idRistorante);
        } catch (Exception e) {
            e.printStackTrace();
            return List.of();
        }
    }

    @Override
    public boolean aggiungiPreferito(int idUtente, int idRistorante) throws RemoteException {
        try {
            return utenteDAO.aggiungiPreferito(idUtente, idRistorante);
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public boolean rimuoviPreferito(int idUtente, int idRistorante) throws RemoteException {
        try {
            return utenteDAO.rimuoviPreferito(idUtente, idRistorante);
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public List<Ristorante> visualizzaPreferiti(int idUtente) throws RemoteException {
        try {
            return utenteDAO.visualizzaPreferiti(idUtente);
        } catch (Exception e) {
            return List.of();
        }
    }

    @Override
    public boolean aggiungiRecensione(int idUtente, int idRistorante, int stelle, String testo) throws RemoteException {
        try {
            return recensioneDAO.inserisci(idUtente, idRistorante, stelle, testo);
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public boolean modificaRecensione(int idRecensione, int stelle, String testo) throws RemoteException {
        try {
            return recensioneDAO.modifica(idRecensione, stelle, testo);
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public boolean eliminaRecensione(int idRecensione) throws RemoteException {
        try {
            return recensioneDAO.elimina(idRecensione);
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public boolean aggiungiRistorante(Ristorante r) throws RemoteException {
        try {
            return ristoranteDAO.inserisci(r);
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public boolean rispostaRecensione(int idRecensione, String risposta) throws RemoteException {
        try {
            return recensioneDAO.aggiungiRisposta(idRecensione, risposta);
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public List<Ristorante> visualizzaRistorantiPropri(int idRistoratore) throws RemoteException {
        try {
            return ristoranteDAO.findByRistoratore(idRistoratore);
        } catch (Exception e) {
            return List.of();
        }
    }

    @Override
    public boolean validaDomicilio(String domicilio) throws RemoteException {
        try {
            return GeoTheKnife.domicilioEsistente(domicilio);
        } catch (IOException e) {
            e.printStackTrace();
            return false;
        }
    }

    @Override
    public boolean impostaPosizioneGuest(String indirizzo) throws RemoteException {
        if (indirizzo == null || indirizzo.isBlank()) {
            return false;
        }
        try {
            float[] f = GeoTheKnife.getLatitudineLongitudine(indirizzo);
            if (f == null) {
                return false;
            }
            setCoordinateGuest(new double[] { f[0], f[1] });
            return true;
        } catch (IOException e) {
            e.printStackTrace();
            return false;
        }
    }

    public static void main(String[] args) {
        try {
            TheKnifeServiceFactoryImpl factory = new TheKnifeServiceFactoryImpl();
            Registry registry = LocateRegistry.createRegistry(1099);
            registry.rebind("TheKnifeFactory", factory);
            System.out.println("Server TheKnife avviato sulla porta 1099.");
        } catch (Exception e) {
            System.err.println("Errore nell'avvio del server RMI:");
            e.printStackTrace();
        }
    }
}