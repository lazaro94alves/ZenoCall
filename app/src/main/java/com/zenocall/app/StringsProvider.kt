package com.zenocall.app

import android.content.Context
import java.util.Locale

object StringsProvider {
    private const val PREF_NAME = "zenocall_prefs"
    private const val KEY_LANG = "app_lang"
    private const val KEY_DARK_MODE = "dark_mode"
    private const val KEY_SETUP_DONE = "setup_done"

    fun getLanguage(context: Context): String {
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_LANG, null)
        if (saved != null) return saved
        val sys = Locale.getDefault().language.lowercase()
        return when {
            sys.startsWith("pt") -> "pt"
            sys.startsWith("es") -> "es"
            else -> "en"
        }
    }

    fun setLanguage(context: Context, lang: String) {
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_LANG, lang).commit()
    }

    fun isDarkMode(context: Context): Boolean {
        return context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DARK_MODE, false)
    }

    fun setDarkMode(context: Context, isDark: Boolean) {
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_DARK_MODE, isDark).commit()
    }

    fun isSetupDone(context: Context): Boolean {
        return context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_SETUP_DONE, false)
    }

    fun setSetupDone(context: Context, done: Boolean) {
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_SETUP_DONE, done).commit()
    }

    fun resetAllPreferences(context: Context) {
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    fun text(lang: String, key: String): String = when (lang) {
        "pt" -> pt[key] ?: en[key] ?: key
        "es" -> es[key] ?: en[key] ?: key
        else -> en[key] ?: key
    }

    private val pt = mapOf(
        "select_lang" to "Selecione seu idioma",
        "btn_start" to "Começar",
        "credits" to "Criado por Lázaro Alves",
        "mode_day" to "☀️ Dia",
        "mode_night" to "🌙 Noite",
        "p2_subtitle" to "Escolha o tempo de proteção contra chamadas desconhecidas:",
        "btn_1d" to "Ativar proteção 1 Dia, 24 horas (Assista 1 Anúncio)",
        "btn_3d" to "Ativar proteção 3 Dias, 72 horas (Assista 3 Anúncios)",
        "btn_7d" to "Ativar proteção 7 Dias, 168 horas (Assista 5 Anúncios)",
        "status_active" to "PROTEÇÃO ATIVA",
        "desc_active" to "Apenas contatos salvos e emergências tocam. Chamadas desconhecidas são silenciadas.",
        "offline_notice" to "Sem internet. Conecte-se para ativar a proteção.",
        "btn_disable" to "Desativar Proteção",
        "disable_hint" to "Esperando ligação de banco, entrega ou código? Desative temporariamente acima.",
        "btn_reset" to "Restaurar do Zero (Voltar ao Início)",
        "confirm_reset" to "Deseja restaurar tudo do zero e voltar para a tela inicial?",
        "confirm_disable" to "Deseja desativar a proteção agora? O tempo restante será zerado.",
        "privacy_link" to "Política de Privacidade",
        "privacy_body" to "O ZenoCall funciona 100% localmente no seu aparelho. Não exige cadastro e seus contatos nunca são enviados a servidores externos. A internet é utilizada apenas para exibir anúncios ao ativar a proteção.",
        "perm_role" to "Definir como App Padrão de Spam",
        "perm_contacts" to "Permitir Acesso aos Contatos",
        "perm_notif" to "Permitir Notificação de Término",
        "perm_battery" to "Otimizar Bateria (Xiaomi/Samsung)",
        "role_guide" to "Na próxima tela, marque apenas a opção: ZENOCALL",
        "contacts_disclosure" to "O ZenoCall verifica seus contatos localmente no aparelho para permitir conhecidos e bloquear números desconhecidos. Seus contatos nunca saem do celular.",
        "ad_step" to "Anúncio %d de %d concluído! Toque abaixo para assistir à próxima propaganda.",
        "ad_next" to "Assistir Próxima Propaganda (%d/%d)",
        "ad_loading" to "Carregando propaganda...",
        "ad_error" to "Não foi possível carregar a propaganda. Verifique sua internet ou bloqueadores de anúncios.",
        "notif_exp_title" to "ZenoCall • Proteção Encerrada",
        "notif_exp_body" to "Sua proteção acabou totalmente. Toque aqui para renovar agora."
    )

    private val en = mapOf(
        "select_lang" to "Select your language",
        "btn_start" to "Start",
        "credits" to "Created by Lázaro Alves",
        "mode_day" to "☀️ Day",
        "mode_night" to "🌙 Night",
        "p2_subtitle" to "Choose your protection duration against unknown callers:",
        "btn_1d" to "Activate 1 Day, 24 hours protection (Watch 1 Ad)",
        "btn_3d" to "Activate 3 Days, 72 hours protection (Watch 3 Ads)",
        "btn_7d" to "Activate 7 Days, 168 hours protection (Watch 5 Ads)",
        "status_active" to "PROTECTION ACTIVE",
        "desc_active" to "Only saved contacts and emergencies ring. Unknown callers are silenced.",
        "offline_notice" to "No internet connection. Go online to activate protection.",
        "btn_disable" to "Turn Off Protection",
        "disable_hint" to "Expecting a bank, delivery or verification call? Turn off temporarily above.",
        "btn_reset" to "Reset Everything (Back to Start)",
        "confirm_reset" to "Reset everything to default and return to the start screen?",
        "confirm_disable" to "Turn off protection now? Remaining time will reset to zero.",
        "privacy_link" to "Privacy Policy",
        "privacy_body" to "ZenoCall operates 100% locally on your device. No account is required and your contacts are never uploaded to any server. Internet is only used to load ads when activating protection.",
        "perm_role" to "Set as Default Caller ID & Spam App",
        "perm_contacts" to "Allow Contacts Access",
        "perm_notif" to "Allow Expiration Notification",
        "perm_battery" to "Optimize Battery (Xiaomi/Samsung)",
        "role_guide" to "On the next screen, select only the option: ZENOCALL",
        "contacts_disclosure" to "ZenoCall checks your contacts locally on your phone to allow known callers and block unknown numbers. Your contacts never leave your device.",
        "ad_step" to "Ad %d of %d completed! Tap below to watch the next ad.",
        "ad_next" to "Watch Next Ad (%d/%d)",
        "ad_loading" to "Loading ad...",
        "ad_error" to "Could not load ad. Check your internet connection or disable ad blockers.",
        "notif_exp_title" to "ZenoCall • Protection Ended",
        "notif_exp_body" to "Your call protection has completely ended. Tap here to renew now."
    )

    private val es = mapOf(
        "select_lang" to "Selecciona tu idioma",
        "btn_start" to "Comenzar",
        "credits" to "Creado por Lázaro Alves",
        "mode_day" to "☀️ Día",
        "mode_night" to "🌙 Noche",
        "p2_subtitle" to "Elige el tiempo de protección contra llamadas desconocidas:",
        "btn_1d" to "Activar protección 1 Día, 24 horas (Ver 1 Anuncio)",
        "btn_3d" to "Activar protección 3 Días, 72 horas (Ver 3 Anuncios)",
        "btn_7d" to "Activar protección 7 Días, 168 horas (Ver 5 Anuncios)",
        "status_active" to "PROTECCIÓN ACTIVA",
        "desc_active" to "Solo suenan tus contactos y emergencias. Las llamadas desconocidas se silencian.",
        "offline_notice" to "Sin conexión a internet. Conéctate para activar la protección.",
        "btn_disable" to "Desactivar Protección",
        "disable_hint" to "¿Esperas llamada de banco, entrega o código? Desactiva temporalmente arriba.",
        "btn_reset" to "Restaurar de Cero (Volver al Inicio)",
        "confirm_reset" to "¿Deseas restaurar todo de cero y volver a la pantalla inicial?",
        "confirm_disable" to "¿Desactivar la protección ahora? El tiempo restante volverá a cero.",
        "privacy_link" to "Política de Privacidad",
        "privacy_body" to "ZenoCall funciona 100% localmente en tu dispositivo. No requiere registro y tus contactos jamás se envían a servidores externos. Internet solo se usa para cargar anuncios al activar la protección.",
        "perm_role" to "Definir como App Predeterminada de Spam",
        "perm_contacts" to "Permitir Acceso a Contactos",
        "perm_notif" to "Permitir Notificación de Término",
        "perm_battery" to "Optimizar Batería (Xiaomi/Samsung)",
        "role_guide" to "En la siguiente pantalla, marca solo la opción: ZENOCALL",
        "contacts_disclosure" to "ZenoCall verifica tus contactos localmente en tu teléfono para permitir conocidos y bloquear desconocidos. Tus contactos nunca salen de tu dispositivo.",
        "ad_step" to "¡Anuncio %d de %d completado! Toca abajo para ver el siguiente anuncio.",
        "ad_next" to "Ver Siguiente Anuncio (%d/%d)",
        "ad_loading" to "Cargando anuncio...",
        "ad_error" to "No se pudo cargar el anuncio. Revisa tu internet o bloqueadores de anuncios.",
        "notif_exp_title" to "ZenoCall • Protección Finalizada",
        "notif_exp_body" to "Tu protección ha terminado por completo. Toca aquí para renovar ahora."
    )
}
