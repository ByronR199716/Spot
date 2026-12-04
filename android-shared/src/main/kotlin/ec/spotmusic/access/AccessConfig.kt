package ec.spotmusic.access

/**
 * Acceso por códigos (mismo servidor y panel que PremiumMusic / YTPremium).
 * La "anon key" de Supabase está pensada para ir dentro de apps: solo da acceso a las
 * funciones públicas (validate_access, get_public_config, get_app_update).
 */
object AccessConfig {
    const val SUPABASE_URL = "https://dcgaxwkxqbyvuwgsionf.supabase.co"
    const val SUPABASE_ANON_KEY =
        "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6ImRjZ2F4d2t4cWJ5dnV3Z3Npb25mIiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTEyMzIxODUsImV4cCI6MjEwNjgwODE4NX0.Bql5bv4ZIPASPw558vnkTz9idcYmqqqWleMYrzcCXsc"

    /** Servicio en la tabla services del panel. SpotMusic y SpotTube usan los mismos códigos. */
    const val SERVICE = "spotmusic"

    /** Código fuente de esta versión (obligación de la licencia GPL-3.0). */
    const val SOURCE_CODE_URL = "https://github.com/ByronR199716/Spot"
}
