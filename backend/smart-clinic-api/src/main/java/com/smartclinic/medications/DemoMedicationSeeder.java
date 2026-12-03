package com.smartclinic.medications;

import com.smartclinic.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/** Loads the DEMO drug set at startup when enabled and the catalogue is empty (development only). */
@Component
public class DemoMedicationSeeder implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(DemoMedicationSeeder.class);
    private final MedicationImporter importer;
    private final MedicationRepository medications;
    private final MedicationDatasetRepository datasets;
    private final boolean enabled;

    public DemoMedicationSeeder(MedicationImporter importer, MedicationRepository medications, MedicationDatasetRepository datasets,
                                AppProperties props) {
        this.importer = importer;
        this.medications = medications;
        this.datasets = datasets;
        this.enabled = props.medications() != null && props.medications().seedDemo();
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        if (!enabled) return;
        if (medications.countByCountryCode("EG") == 0) {
            try (var r = new InputStreamReader(new ClassPathResource("medications/medications_EG_demo.csv").getInputStream(), StandardCharsets.UTF_8)) {
                var res = importer.importMedications("EG", r, "DEMO (not for clinical use)", "demo-1", true, "seed");
                log.warn("Loaded {} DEMO medications for EG — not for clinical use", res.imported());
            }
        }
        if (datasets.findById("INTERACTIONS").isEmpty()) {
            try (var r = new InputStreamReader(new ClassPathResource("medications/interactions_demo.csv").getInputStream(), StandardCharsets.UTF_8)) {
                var res = importer.importInteractions(r, "DEMO (not for clinical use)", "demo-1", true, "seed");
                log.warn("Loaded {} DEMO interaction rules — not for clinical use", res.imported());
            }
        }
    }
}
