package fr.piwi.moisson.reglages;

import fr.piwi.moisson.MoissonClient;
import fr.piwi.moisson.MoissonConfig;
import me.shedaniel.clothconfig2.api.ConfigBuilder;
import me.shedaniel.clothconfig2.api.ConfigCategory;
import me.shedaniel.clothconfig2.api.ConfigEntryBuilder;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Écran de réglages (Cloth Config) : les mêmes valeurs que config/moisson.json, enregistrées dedans. */
final class EcranReglages {
	private EcranReglages() {
	}

	static Screen creer(Screen parent) {
		MoissonConfig c = MoissonClient.config();
		MoissonConfig d = new MoissonConfig();
		ConfigBuilder builder = ConfigBuilder.create()
				.setParentScreen(parent)
				.setTitle(Component.translatable("moisson.config.titre"));
		ConfigEntryBuilder e = builder.entryBuilder();

		ConfigCategory parcours = builder.getOrCreateCategory(Component.translatable("moisson.config.parcours"));
		parcours.addEntry(e.startBooleanToggle(t("allersRetours"), c.allersRetours).setDefaultValue(d.allersRetours)
				.setTooltip(t("allersRetours.aide")).setSaveConsumer(v -> c.allersRetours = v).build());
		parcours.addEntry(e.startBooleanToggle(t("balayage"), c.balayage).setDefaultValue(d.balayage)
				.setTooltip(t("balayage.aide")).setSaveConsumer(v -> c.balayage = v).build());
		parcours.addEntry(e.startBooleanToggle(t("rangee"), c.rangee).setDefaultValue(d.rangee)
				.setTooltip(t("rangee.aide")).setSaveConsumer(v -> c.rangee = v).build());
		parcours.addEntry(e.startBooleanToggle(t("ligneRetour"), c.ligneRetour).setDefaultValue(d.ligneRetour)
				.setTooltip(t("ligneRetour.aide")).setSaveConsumer(v -> c.ligneRetour = v).build());
		parcours.addEntry(e.startIntSlider(t("ecartCouloirs"), c.ecartCouloirs, 3, 7).setDefaultValue(d.ecartCouloirs)
				.setTooltip(t("ecartCouloirs.aide")).setSaveConsumer(v -> c.ecartCouloirs = v).build());
		parcours.addEntry(e.startIntSlider(t("tailleChampMax"), c.tailleChampMax, 8, 128).setDefaultValue(d.tailleChampMax)
				.setTooltip(t("tailleChampMax.aide")).setSaveConsumer(v -> c.tailleChampMax = v).build());

		ConfigCategory zone = builder.getOrCreateCategory(Component.translatable("moisson.config.zone"));
		zone.addEntry(e.startIntSlider(t("rayon"), c.rayon, 2, 64).setDefaultValue(d.rayon)
				.setTooltip(t("rayon.aide")).setSaveConsumer(v -> c.rayon = v).build());
		zone.addEntry(e.startIntSlider(t("hauteur"), c.hauteur, 1, 8).setDefaultValue(d.hauteur)
				.setTooltip(t("hauteur.aide")).setSaveConsumer(v -> c.hauteur = v).build());
		zone.addEntry(e.startBooleanToggle(t("retourAuDepart"), c.retourAuDepart).setDefaultValue(d.retourAuDepart)
				.setTooltip(t("retourAuDepart.aide")).setSaveConsumer(v -> c.retourAuDepart = v).build());
		zone.addEntry(e.startBooleanToggle(t("arreterQuandFini"), c.arreterQuandFini).setDefaultValue(d.arreterQuandFini)
				.setTooltip(t("arreterQuandFini.aide")).setSaveConsumer(v -> c.arreterQuandFini = v).build());

		ConfigCategory cultures = builder.getOrCreateCategory(Component.translatable("moisson.config.cultures"));
		cultures.addEntry(e.startBooleanToggle(t("semis"), c.semis).setDefaultValue(d.semis)
				.setTooltip(t("semis.aide")).setSaveConsumer(v -> c.semis = v).build());
		cultures.addEntry(e.startBooleanToggle(t("cacao"), c.cacao).setDefaultValue(d.cacao)
				.setSaveConsumer(v -> c.cacao = v).build());
		cultures.addEntry(e.startBooleanToggle(t("tiges"), c.tiges).setDefaultValue(d.tiges)
				.setTooltip(t("tiges.aide")).setSaveConsumer(v -> c.tiges = v).build());
		cultures.addEntry(e.startBooleanToggle(t("fruits"), c.fruits).setDefaultValue(d.fruits)
				.setTooltip(t("fruits.aide")).setSaveConsumer(v -> c.fruits = v).build());
		cultures.addEntry(e.startBooleanToggle(t("baies"), c.baies).setDefaultValue(d.baies)
				.setSaveConsumer(v -> c.baies = v).build());
		cultures.addEntry(e.startBooleanToggle(t("replanter"), c.replanter).setDefaultValue(d.replanter)
				.setSaveConsumer(v -> c.replanter = v).build());
		cultures.addEntry(e.startBooleanToggle(t("poudreDOs"), c.poudreDOs).setDefaultValue(d.poudreDOs)
				.setTooltip(t("poudreDOs.aide")).setSaveConsumer(v -> c.poudreDOs = v).build());
		cultures.addEntry(e.startBooleanToggle(t("ramasser"), c.ramasser).setDefaultValue(d.ramasser)
				.setSaveConsumer(v -> c.ramasser = v).build());
		cultures.addEntry(e.startBooleanToggle(t("houe"), c.houe).setDefaultValue(d.houe)
				.setTooltip(t("houe.aide")).setSaveConsumer(v -> c.houe = v).build());
		cultures.addEntry(e.startBooleanToggle(t("meilleurOutil"), c.meilleurOutil).setDefaultValue(d.meilleurOutil)
				.setTooltip(t("meilleurOutil.aide")).setSaveConsumer(v -> c.meilleurOutil = v).build());

		ConfigCategory inventaire = builder.getOrCreateCategory(Component.translatable("moisson.config.inventaire"));
		inventaire.addEntry(e.startBooleanToggle(t("remplirShulkers"), c.remplirShulkers).setDefaultValue(d.remplirShulkers)
				.setTooltip(t("remplirShulkers.aide")).setSaveConsumer(v -> c.remplirShulkers = v).build());
		inventaire.addEntry(e.startIntSlider(t("grainesGardees"), c.grainesGardees, 16, 256).setDefaultValue(d.grainesGardees)
				.setTooltip(t("grainesGardees.aide")).setSaveConsumer(v -> c.grainesGardees = v).build());
		inventaire.addEntry(e.startBooleanToggle(t("arretInventairePlein"), c.arretInventairePlein).setDefaultValue(d.arretInventairePlein)
				.setTooltip(t("arretInventairePlein.aide")).setSaveConsumer(v -> c.arretInventairePlein = v).build());
		inventaire.addEntry(e.startBooleanToggle(t("arretSansGraines"), c.arretSansGraines).setDefaultValue(d.arretSansGraines)
				.setSaveConsumer(v -> c.arretSansGraines = v).build());

		ConfigCategory naturel = builder.getOrCreateCategory(Component.translatable("moisson.config.naturel"));
		naturel.addEntry(e.startIntSlider(t("delaiMin"), c.delaiMin, 1, 40).setDefaultValue(d.delaiMin)
				.setTooltip(t("delai.aide")).setSaveConsumer(v -> c.delaiMin = v).build());
		naturel.addEntry(e.startIntSlider(t("delaiMax"), c.delaiMax, 1, 80).setDefaultValue(d.delaiMax)
				.setTooltip(t("delai.aide")).setSaveConsumer(v -> c.delaiMax = v).build());
		naturel.addEntry(e.startIntSlider(t("vitesseRegard"), c.vitesseRegard, 5, 90).setDefaultValue(d.vitesseRegard)
				.setTooltip(t("vitesseRegard.aide")).setSaveConsumer(v -> c.vitesseRegard = v).build());
		naturel.addEntry(e.startDoubleField(t("portee"), c.portee).setDefaultValue(d.portee).setMin(2).setMax(4.5)
				.setTooltip(t("portee.aide")).setSaveConsumer(v -> c.portee = v).build());
		naturel.addEntry(e.startBooleanToggle(t("cameraVivante"), c.cameraVivante).setDefaultValue(d.cameraVivante)
				.setTooltip(t("cameraVivante.aide")).setSaveConsumer(v -> c.cameraVivante = v).build());
		naturel.addEntry(e.startDoubleField(t("amplitudeCamera"), c.amplitudeCamera).setDefaultValue(d.amplitudeCamera)
				.setMin(0).setMax(5).setTooltip(t("amplitudeCamera.aide")).setSaveConsumer(v -> c.amplitudeCamera = v).build());

		ConfigCategory securite = builder.getOrCreateCategory(Component.translatable("moisson.config.securite"));
		securite.addEntry(e.startBooleanToggle(t("arretDegats"), c.arretDegats).setDefaultValue(d.arretDegats)
				.setSaveConsumer(v -> c.arretDegats = v).build());
		securite.addEntry(e.startIntSlider(t("vieMin"), c.vieMin, 0, 19).setDefaultValue(d.vieMin)
				.setTooltip(t("vieMin.aide")).setSaveConsumer(v -> c.vieMin = v).build());
		securite.addEntry(e.startIntSlider(t("rayonMonstres"), c.rayonMonstres, 0, 32).setDefaultValue(d.rayonMonstres)
				.setTooltip(t("rayonMonstres.aide")).setSaveConsumer(v -> c.rayonMonstres = v).build());
		securite.addEntry(e.startBooleanToggle(t("arretTeleportation"), c.arretTeleportation).setDefaultValue(d.arretTeleportation)
				.setSaveConsumer(v -> c.arretTeleportation = v).build());
		securite.addEntry(e.startBooleanToggle(t("notificationBureau"), c.notificationBureau).setDefaultValue(d.notificationBureau)
				.setTooltip(t("notificationBureau.aide")).setSaveConsumer(v -> c.notificationBureau = v).build());
		securite.addEntry(e.startBooleanToggle(t("sonArret"), c.sonArret).setDefaultValue(d.sonArret)
				.setSaveConsumer(v -> c.sonArret = v).build());
		securite.addEntry(e.startBooleanToggle(t("hud"), c.hud).setDefaultValue(d.hud)
				.setSaveConsumer(v -> c.hud = v).build());

		builder.setSavingRunnable(() -> {
			c.normaliser();
			c.sauver();
			// Le fichier a pu être relu pendant que l'écran était ouvert : ce qui est affiché fait foi.
			MoissonClient.remplacer(c);
		});
		return builder.build();
	}

	private static Component t(String cle) {
		return Component.translatable("moisson.config." + cle);
	}
}
