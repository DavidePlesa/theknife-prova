package theknife.client;

import javafx.application.Platform;
import theknife.common.TheKnifeService;
import theknife.common.TheKnifeServiceFactory;

import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;

public final class GestoreRichieste {

    private static final GestoreRichieste ISTANZA = new GestoreRichieste();
    private TheKnifeService servizio;

    private GestoreRichieste() {
    }

    public static GestoreRichieste getInstance() {
        return ISTANZA;
    }

    /**
     * Synchronized perché in HomeController.init() partono due Slave insieme
     * (caricaCitta e caricaRistoranti): così solo il primo fa la lookup e
     * entrambi condividono la stessa sessione remota (e le coordinateGuest).
     */
    public synchronized TheKnifeService getService() throws Exception {
        if (servizio == null) {
            Registry registry = LocateRegistry.getRegistry("localhost", 1099);
            TheKnifeServiceFactory factory = (TheKnifeServiceFactory) registry.lookup("TheKnifeFactory");
            servizio = factory.getService();
        }
        return servizio;
    }

    private synchronized void resetService() {
        servizio = null;
    }

    /** Master (thread JavaFX): crea e avvia uno Slave dedicato per la richiesta. */
    public <T> void exec(Operazione<T> operazione, Esito<T> esito) {
        Slave<T> slave = new Slave<T>(operazione, esito);
        slave.setDaemon(true);
        slave.start();
    }

    /** Slave: esegue una singola operazione RMI in background e aggiorna la GUI. */
    private class Slave<T> extends Thread {
        private final Operazione<T> operazione;
        private final Esito<T> esito;

        Slave(Operazione<T> operazione, Esito<T> esito) {
            super("Slave-RMI");
            this.operazione = operazione;
            this.esito = esito;
        }

        @Override
        public void run() {
            try {
                final T risultato = operazione.esegui();
                Platform.runLater(new Runnable() {
                    @Override
                    public void run() {
                        esito.successo(risultato);
                    }
                });
            } catch (final Exception ex) {
                if (ex instanceof RemoteException) {
                    resetService();
                }
                Platform.runLater(new Runnable() {
                    @Override
                    public void run() {
                        esito.errore(ex);
                    }
                });
            }
        }
    }
}