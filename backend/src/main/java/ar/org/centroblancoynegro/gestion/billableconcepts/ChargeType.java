package ar.org.centroblancoynegro.gestion.billableconcepts;

/** Qué se cobra, igual al enum {@code charge_type} de la base. */
public enum ChargeType {
    /** Cuota societaria: de una categoría de socio. */
    MEMBERSHIP,
    /** Actividad: de un grupo y, si es una tarifa especial, también de una categoría. */
    ACTIVITY,
    /** Esporádico: ni de un grupo ni de una categoría. */
    OTHER
}
