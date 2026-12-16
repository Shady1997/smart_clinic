package com.smartclinic.intelligence;

import com.smartclinic.appointments.domain.Appointment;

import java.time.ZoneId;
import java.util.List;

/** Test access to package-private helpers. */
public final class IntelligenceAccess {
    private IntelligenceAccess() {}
    public static List<IntelligenceService.Risk> risks(List<Appointment> past, List<Appointment> upcoming, ZoneId z) { return IntelligenceService.risks(past, upcoming, z); }
    public static int[][] demand(List<Appointment> l, ZoneId z) { return IntelligenceService.demand(l, z); }
}
