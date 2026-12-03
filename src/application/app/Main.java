package application.app;

import application.controlador.Controlador;
import application.controlador.VistaControlador;
import application.modelo.datos.RepositorioDatos;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

// Punto de entrada de la aplicacion JavaFX
public class Main extends Application {

    private Controlador controlador;

    @Override
    public void start(Stage primaryStage) {
        try {
            FXMLLoader cargador = new FXMLLoader(getClass().getResource("/application/vista/PuntoDeVenta.fxml"));
            Parent raiz = cargador.load();

            VistaControlador vistaControlador = cargador.getController();
            controlador = new Controlador(vistaControlador);

            Scene escena = new Scene(raiz);
            escena.getStylesheets().add(getClass().getResource("/application/vista/estilos.css").toExternalForm());
            primaryStage.setTitle("Punto de Venta - Papelería");
            primaryStage.setScene(escena);
            primaryStage.setMinWidth(950);
            primaryStage.setMinHeight(650);
            primaryStage.show();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    @Override
    public void stop() {
        if (controlador != null) {
            controlador.detenerReloj();
        }
        RepositorioDatos.getInstancia().cerrarConexion();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
