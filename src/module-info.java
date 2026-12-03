module ProyectoPuntoDeVenta {
	requires javafx.controls;
	requires javafx.fxml;
	requires javafx.graphics;
	requires javafx.base;

	requires java.sql;
	requires java.desktop;
	requires java.xml;
	requires java.net.http;
	requires java.naming;
	requires jasperreports;

	exports application.app;
	exports application.modelo;
	exports application.modelo.datos;
	exports application.modelo.ia;
	exports application.modelo.reporte;
	exports application.modelo.servicio;
	exports application.controlador;

	opens application.app to javafx.graphics;
	opens application.controlador to javafx.fxml, javafx.graphics;
	opens application.modelo to javafx.base;
}
