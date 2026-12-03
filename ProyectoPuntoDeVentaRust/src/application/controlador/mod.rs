pub mod controlador;
pub mod controlador_ia;
pub mod vista_controlador;

pub use controlador::{Controlador, UiDispatcher, UserEvent};
pub use controlador_ia::ControladorIA;
pub use vista_controlador::VistaControlador;
