package com.astar.reina.ui.components

import com.astar.reina.domain.model.CloudError
import com.astar.reina.domain.model.ProviderId

/** Nombre visible de cada proveedor. */
val ProviderId.label: String
    get() = when (this) {
        ProviderId.MLKIT -> "ML Kit (teléfono)"
        ProviderId.MYMEMORY -> "MyMemory"
        ProviderId.AZURE -> "Azure Translator"
        ProviderId.GOOGLE_V2 -> "Google Cloud"
    }

/** Aviso cuando se pidió la nube y se tradujo en el teléfono. */
fun cloudFallbackMessage(error: CloudError): String = when (error) {
    CloudError.NOT_CONFIGURED -> "La nube no está activada o configurada. Revísalo en Ajustes."
    CloudError.QUOTA -> "Se llegó al 90 % del límite gratuito del proveedor; se usó la traducción del teléfono."
    CloudError.AUTH -> "El proveedor rechazó la clave. Revísala en Ajustes; se usó la traducción del teléfono."
    CloudError.NETWORK -> "Sin conexión con el proveedor; se usó la traducción del teléfono."
    CloudError.UNSUPPORTED_LANGUAGE -> "El proveedor no admite ese idioma; se usó la traducción del teléfono."
    CloudError.OTHER -> "El proveedor falló; se usó la traducción del teléfono."
}
