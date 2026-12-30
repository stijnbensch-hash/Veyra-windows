package com.veyra.windows.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.legal.LicenseCatalog
import com.veyra.windows.data.legal.LicenseComponent
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.VeyraBackButton

/** Opent een adres uit deze schermen in de standaardbrowser; mislukt stil als dat niet kan. */
private fun openLink(url: String) {
    runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(url)) }
}

@Composable
private fun LegalCard(title: String? = null, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .veyraCard(radius = 18.dp)
            .padding(20.dp),
    ) {
        if (title != null) {
            Text(title, style = MaterialTheme.typography.h4, color = Color.White)
            Spacer(Modifier.height(8.dp))
        }
        content()
    }
}

@Composable
private fun LegalParagraph(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.body2,
        color = VeyraColors.secondary,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

@Composable
private fun LegalLinkRow(label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = VeyraColors.cyan,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
        Text("›", color = VeyraColors.secondary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

/**
 * Instellingen → Privacybeleid (Apple: `VeyraPrivacyPolicyView`): wat Veyra met gegevens doet, in
 * dezelfde secties en met dezelfde zinnen, aangepast aan de Windows-sleutelopslag.
 */
@Composable
fun PrivacyPolicyContent() {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        LegalCard {
            LegalParagraph("Veyra gebruikt geen gegevens voor advertenties of tracking en verkoopt ze niet.")
        }
        LegalCard("Op dit toestel") {
            LegalParagraph(
                "Op dit toestel blijven je instellingen en afspeelvoorkeuren staan; afbeeldingen worden " +
                    "tijdelijk in het geheugen geladen en niet bewaard. Aanmeldgegevens van IPTV, " +
                    "mediaservers en Trakt en je eigen API-sleutels staan in de Windows Credential Manager.",
            )
        }
        LegalCard("Alleen als je de functie gebruikt") {
            LegalParagraph("TMDB levert filminformatie en afbeeldingen. Daarvoor stuurt Veyra een opvraag van de titel.")
            LegalParagraph(
                "Trakt is vrijwillig. Na koppelen leest Veyra je profiel, kijkgeschiedenis, lijsten en " +
                    "beoordelingen. De afgespeelde titel en het bekeken percentage gaan alleen naar Trakt " +
                    "als je dat zelf inschakelt.",
            )
            LegalParagraph(
                "Kronix is vrijwillig en gebruikt je eigen Kronix-account. Na koppelen is Kronix de bron " +
                    "van je kijkgeschiedenis, favorieten, kijklijst, cijfers, collecties en lijsten: Veyra " +
                    "stuurt je kijkbeurten (titel, seizoen en afleveringsnummer, kijkmoment, positie en of " +
                    "je klaar was) en leest ze terug. Het toestel bewaart die dan niet op schijf; alleen wat " +
                    "nog niet verstuurd is wacht kort tot er verbinding is. Er gaan nooit streamadressen, " +
                    "inloggegevens of namen van bronnen mee, en Veyra ziet je wachtwoord niet. Je ontkoppelt " +
                    "bij Instellingen, Kronix.",
            )
            LegalParagraph(
                "OpenSubtitles ontvangt een IMDb-identificatie en, bij series, het seizoen en " +
                    "afleveringsnummer, wanneer ondertitels zoeken aan staat; daarbij gaat ook een korte " +
                    "code uit het begin en einde van het bestand mee, zodat de ondertitel bij precies dit " +
                    "bestand past.",
            )
            LegalParagraph(
                "SubDL en SubSource doen alleen mee als je zelf je eigen sleutel invult. Zij ontvangen " +
                    "een IMDb-identificatie (of de titel als die er niet is) met het seizoen, het " +
                    "afleveringsnummer en de taal, en geen code uit het bestand.",
            )
            LegalParagraph(
                "OMDb wordt bevraagd als er een sleutel is ingesteld. fanart.tv, MDBList (ratings op basis " +
                    "van het TMDB-id van een titel) en IntroDB alleen als je zelf een sleutel invult.",
            )
            LegalParagraph(
                "Je mediaserver en IPTV-provider zijn adressen die je zelf instelt. Veyra stuurt die " +
                    "gegevens alleen naar die server.",
            )
            LegalParagraph(
                "Bij een gekoppelde mediaserver bewaart Veyra daar een korte samenvatting van je " +
                    "kijkvoortgang: de laatste positie per titel, of je iets hebt afgekeken en je " +
                    "genrevoorkeur. Daarmee gaat een toestel van een ander merk op dezelfde plek verder. Er " +
                    "gaan geen adressen, inloggegevens of namen van bronnen in mee. Je zet het uit bij " +
                    "Instellingen, Mediaservers.",
            )
            LegalParagraph(
                "Zet je de backup aan bij Instellingen, Backup, dan bewaart je eigen mediaserver één " +
                    "backup per kijkaccount: je app-instellingen, de mediaservers en Live TV-providers die " +
                    "je daar invoerde met hun sleutels, je eigen lijsten en je kijkgeschiedenis van dit " +
                    "toestel. Die staat versleuteld op jouw server, niet bij Veyra, en komt pas terug als " +
                    "je na het aanmelden zelf op Terugzetten drukt. Je wachtwoord en de koppelingen met " +
                    "Trakt en Simkl gaan er niet in. Je verwijdert hem bij Instellingen, Backup.",
            )
            LegalParagraph(
                "Podcasts: bij zoeken en aanbevelingen gaan je zoekterm of aanbieder, taal en land naar " +
                    "Podcast Index; feeds en afleveringen komen van de uitgever. Met een Kronix-koppeling " +
                    "gaan je luistervoortgang, openbare feedadressen en namen van luisterprofielen mee; " +
                    "persoonlijke feeds blijven op dit toestel.",
            )
        }
        LegalCard("Metingen delen") {
            LegalParagraph(
                "Dit staat aan tot je het uitzet bij Instellingen, Data. Veyra stuurt dan elke minuut cijfers over de app " +
                    "zelf: starttijd, haperingen, weggevallen beelden en geheugen, met de versie van Veyra en Windows. " +
                    "Zonder Kronix-koppeling gaat dat zonder account.",
            )
            LegalParagraph(
                "Met Kronix gekoppeld horen daar ook bij: hoe lang zoeken en openen duurden, hoe vaak het afspelen " +
                    "stilviel, het soort bron, een vast woord voor wat er misging, of sportmeldingen op tijd kwamen en, tenzij je dat uitzet, de regels " +
                    "uit het foutenlogboek. Nooit een titel, streamadres, bronnaam of sleutel. Zet je het uit, dan wist " +
                    "Veyra wat nog wachtte en meldt dit toestel zich af.",
            )
        }
        LegalCard("Delen met vrienden") {
            LegalParagraph(
                "Delen met vrienden via Kronix is vrijwillig. Je kijkactiviteit is alleen zichtbaar als je " +
                    "dat zelf aanzet, Taste Match alleen als jullie het allebei aanzetten, en je " +
                    "kijkdagboek zie alleen jij. Melden en blokkeren kan bij de regel zelf.",
            )
        }
        LegalCard {
            LegalLinkRow("Vragen en meldingen: Veyra op Discord") {
                openLink("https://discord.gg/sMxb9BWXez")
            }
        }
        LegalCard {
            LegalLinkRow("Trakt-privacybeleid") { openLink("https://trakt.tv/privacy") }
        }
    }
}

/**
 * Instellingen → Licenties (Apple: `LicensesView`): de open-sourcecomponenten met volledige
 * licentieteksten. Een regel opent het detail met bronadres en de teksten per onderdeel.
 */
@Composable
fun LicensesContent() {
    var selected by remember { mutableStateOf<LicenseComponent?>(null) }
    val current = selected
    if (current != null) {
        LicenseDetailContent(component = current, onBack = { selected = null })
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        LegalCard("TMDB") {
            LegalParagraph(
                "Deze app gebruikt de TMDB-API, maar wordt niet door TMDB goedgekeurd of gecertificeerd. " +
                    "Filminformatie en afbeeldingen komen van TMDB.",
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LicenseCatalog.components.forEach { component ->
                val interaction = remember { MutableInteractionSource() }
                val hovered by interaction.collectIsHoveredAsState()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .veyraCard(active = hovered, radius = 14.dp)
                        .hoverable(interaction)
                        .clickable(interactionSource = interaction, indication = null) { selected = component }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(component.name, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(component.detail, color = VeyraColors.secondary, fontSize = 12.sp)
                        Text(
                            component.licenseName,
                            color = VeyraColors.cyan.copy(alpha = 0.85f),
                            fontSize = 11.sp,
                        )
                    }
                    Text("›", color = VeyraColors.secondary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Text(
            "Veyra's afspeel-engine en netwerktoegang zijn gebouwd op deze open-sourcebibliotheken. Hun " +
                "licenties verplichten het opnemen van deze teksten in de app.",
            color = VeyraColors.faint,
            fontSize = 12.sp,
            modifier = Modifier.widthIn(max = 760.dp),
        )
    }
}

@Composable
private fun LicenseDetailContent(component: LicenseComponent, onBack: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            VeyraBackButton(onClick = onBack)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(component.name, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(component.detail, color = Color.White.copy(alpha = 0.65f), fontSize = 14.sp)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(component.sourceLabel, color = VeyraColors.secondary, fontSize = 13.sp)
            LegalLinkRow("Bekijk de broncode van deze versie") { openLink(component.sourceUrl) }
        }
        component.texts.forEach { (title, body) ->
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, color = VeyraColors.cyan, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                LicenseTextBody(body)
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

/** Een lange licentietekst in stukken, zoals Apple's `LicenseTextBody` (120 regels per stuk). */
@Composable
private fun LicenseTextBody(text: String) {
    val pieces = remember(text) {
        val lines = text.split('\n')
        lines.chunked(120).map { it.joinToString("\n") }
    }
    Column {
        pieces.forEach { piece ->
            SelectionContainer {
                Text(
                    text = piece,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = Color.White.copy(alpha = 0.78f),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
