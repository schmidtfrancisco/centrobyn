package ar.org.centroblancoynegro.gestion.emails;

/** Plantillas de los correos de la cola. Se guarda el nombre en {@code email_deliveries.template}. */
public enum EmailTemplate {
    RECEIPT,
    /** Enlace para que un usuario nuevo defina su contraseña. */
    INVITATION,
    /** Enlace para cambiar la contraseña de un usuario que ya la tiene. */
    PASSWORD_RESET
}
