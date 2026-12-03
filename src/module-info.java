module ProyectoPuntoDeVenta {
	requires javafx.controls;
	requires javafx.fxml;
	requires javafx.graphics;
	requires javafx.base;

	requires java.sql;
	requires java.desktop;
	requires java.xml;
<<<<<<< HEAD
	requires java.net.http;
=======
>>>>>>> 65c6be271f5caa14788110a5128a3a4fd70cf717
	requires java.naming;
	requires jasperreports;

	exports application.app;
	exports application.modelo;
	exports application.modelo.datos;
<<<<<<< HEAD
	exports application.modelo.ia;
=======
>>>>>>> 65c6be271f5caa14788110a5128a3a4fd70cf717
	exports application.modelo.reporte;
	exports application.modelo.servicio;
	exports application.controlador;

	opens application.app to javafx.graphics;
	opens application.controlador to javafx.fxml, javafx.graphics;
	opens application.modelo to javafx.base;
}
