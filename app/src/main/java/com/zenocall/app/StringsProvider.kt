package com.zenocall.app

import android.content.Context
import java.util.Locale

object StringsProvider {
    private const val PREF_NAME = "zenocall_prefs"
    private const val KEY_LANG = "app_lang"
    private const val KEY_NICK = "user_nick"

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

    fun getNickname(context: Context): String {
        return context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_NICK, "") ?: ""
    }

    fun setNickname(context: Context, nick: String) {
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_NICK, nick.trim().take(24)).commit()
    }

    fun text(lang: String, key: String): String = when (lang) {
        "pt" -> pt[key] ?: en[key] ?: key
        "es" -> es[key] ?: en[key] ?: key
        else -> en[key] ?: key
    }

    private val en = mapOf(
        "greeting_default" to "100% Offline Call Shield • Global Protection",
        "greeting_user" to "Hello, %s • Global Call Shield",
        "status_active" to "PROTECTION ACTIVE",
        "status_inactive" to "PROTECTION OFF",
        "desc_active" to "Only saved contacts & emergencies ring. Unknown carrier calls are silenced.",
        "desc_inactive" to "Activate below to block 100% of unknown carrier calls silently.",
        "offline_notice" to "No internet connection. Connect online to activate or extend.",
        "btn_24h" to "Activate 24h Shield (Watch 1 Ad)",
        "btn_72h" to "Extended 72h Shield (Watch 3 Ads)",
        "btn_disable" to "Turn Off Protection",
        "disable_hint" to "Expecting a bank, delivery or verification call? Turn off temporarily above.",
        "privacy_link" to "Privacy Policy & Local Data",
        "perm_role" to "Set as Default Caller ID & Spam App",
        "perm_contacts" to "Allow Local Contacts Access",
        "perm_notif" to "Allow Expiration Reminder",
        "perm_battery" to "Optimize Battery (Xiaomi/Samsung)",
        "contacts_disclosure" to "ZenoCall checks your contacts locally on your device to allow known callers and block unknown numbers. Your contacts never leave your phone.",
        "ad_step" to "Ad %d of 3 completed! Tap below for the next ad to unlock 72h.",
        "ad_next" to "Watch Next Ad (%d/3)",
        "ad_take_24h" to "Activate 24h Now",
        "ad_loading" to "Loading ad...",
        "ad_error" to "Could not load ad. Check internet or disable ad blockers.",
        "confirm_disable" to "Turn off protection now? Remaining time will reset to zero.",
        "notif_exp_title" to "Call Protection Expired",
        "notif_exp_body" to "Your 24h/72h shield has ended. Unknown callers are no longer blocked.",
        "privacy_body" to "ZenoCall works 100% locally on your device. No account is required and your contacts are never uploaded to any server. Internet is only used to load ads when activating or extending protection."
    )

    private val es = mapOf(
        "greeting_default" to "Escudo 100% Offline • Protección Global",
        "greeting_user" to "Hola, %s • Escudo Global",
        "status_active" to "PROTECCIÓN ACTIVA",
        "status_inactive" to "PROTECCIÓN DESACTIVADA",
        "desc_active" to "Solo suenan tus contactos y emergencias. Llamadas desconocidas silenciadas.",
        "desc_inactive" to "Activa abajo para bloquear el 100% de llamadas desconocidas en silencio.",
        "offline_notice" to "Sin internet. Conéctate para activar o extender la protección.",
        "btn_24h" to "Activar Escudo 24h (Ver 1 Anuncio)",
        "btn_72h" to "Protección Extendida 72h (Ver 3 Anuncios)",
        "btn_disable" to "Desactivar Protección",
        "disable_hint" to "¿Esperas llamada de banco, entrega o código? Desactiva temporalmente arriba.",
        "privacy_link" to "Política de Privacidad y Datos Locales",
        "perm_role" to "Definir como App Predeterminada de Spam",
        "perm_contacts" to "Permitir Acceso Local a Contactos",
        "perm_notif" to "Permitir Aviso de Vencimiento",
        "perm_battery" to "Optimizar Batería (Xiaomi/Samsung)",
        "contacts_disclosure" to "ZenoCall verifica tus contactos localmente en tu teléfono para permitir conocidos y bloquear desconocidos. Tus contactos nunca salen de tu dispositivo.",
        "ad_step" to "¡Anuncio %d de 3 completado! Toca abajo para el siguiente y liberar 72h.",
        "ad_next" to "Ver Siguiente Anuncio (%d/3)",
        "ad_take_24h" to "Activar 24h Ahora",
        "ad_loading" to "Cargando anuncio...",
        "ad_error" to "No se pudo cargar el anuncio. Revisa tu conexión o bloqueadores de anuncios.",
        "confirm_disable" to "¿Desactivar protección ahora? El tiempo restante volverá a cero.",
        "notif_exp_title" to "Protección Expirada",
        "notif_exp_body" to "Tu escudo de 24h/72h ha finalizado. Las llamadas desconocidas ya no están bloqueadas.",
        "privacy_body" to "ZenoCall funciona 100% localmente en tu dispositivo. No requiere registro y tus contactos jamás se envían a servidores. Internet solo se usa para cargar anuncios al activar o extender."
    )

    private val pt = mapOf(
        "greeting_default" to "Escudo 100% Offline • Proteção Global",
        "greeting_user" to "Olá, %s • Escudo Global",
        "status_active" to "PROTEÇÃO ATIVA",
        "status_inactive" to "PROTEÇÃO DESATIVADA",
        "desc_active" to "Apenas contatos salvos e emergências tocam. Chamadas desconhecidas silenciadas.",
        "desc_inactive" to "Ative abaixo para bloquear 100% das chamadas desconhecidas em silêncio.",
        "offline_notice" to "Sem internet. Conecte-se para ativar ou estender a proteção.",
        "btn_24h" to "Ativar Proteção 24h (Assistir 1 Anúncio)",
        "btn_72h" to "Proteção Estendida 72h (Assistir 3 Anúncios)",
        "btn_disable" to "Desligar Proteção",
        "disable_hint" to "Esperando ligação de banco, entrega ou código? Desligue temporariamente acima.",
        "privacy_link" to "Política de Privacidade e Dados Locais",
        "perm_role" to "Definir como App Padrão de Spam",
        "perm_contacts" to "Permitir Acesso Local aos Contatos",
        "perm_notif" to "Permitir Aviso de Vencimento",
        "perm_battery" to "Otimizar Bateria (Xiaomi/Samsung)",
        "contacts_disclosure" to "O ZenoCall verifica seus contatos localmente no aparelho para liberar conhecidos e bloquear desconhecidos. Seus contatos nunca saem do celular.",
        "ad_step" to "Anúncio %d de 3 concluído! Toque abaixo para o próximo vídeo e liberar 72h.",
        "ad_next" to "Assistir Próximo Anúncio (%d/3)",
        "ad_take_24h" to "Ativar 24h Agora",
        "ad_loading" to "Carregando anúncio...",
        "ad_error" to "Não foi possível carregar o anúncio. Verifique a internet ou bloqueadores de anúncios.",
        "confirm_disable" to "Desligar proteção agora? O tempo restante será zerado.",
        "notif_exp_title" to "Proteção Expirada",
        "notif_exp_body" to "Seu escudo de 24h/72h terminou. Chamadas desconhecidas não estão mais bloqueadas.",
        "privacy_body" to "O ZenoCall funciona 100% localmente no seu aparelho. Não exige cadastro e seus contatos nunca são enviados a servidores. A internet é usada apenas para carregar anúncios ao ativar ou estender."
    )
}
