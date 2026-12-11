import { useState } from 'react';
import {
  Avatar, Box, Button, Card, CardContent, Chip, Collapse, Divider, Link, Stack, Typography,
} from '@mui/material';
import LocationOnOutlined from '@mui/icons-material/LocationOnOutlined';
import PhoneOutlined from '@mui/icons-material/PhoneOutlined';
import WhatsApp from '@mui/icons-material/WhatsApp';
import MapOutlined from '@mui/icons-material/MapOutlined';
import LocalOfferOutlined from '@mui/icons-material/LocalOfferOutlined';
import ScheduleOutlined from '@mui/icons-material/ScheduleOutlined';
import { useTranslation } from 'react-i18next';
import { formatMoney } from '@/modules/payments/money';
import { waLink } from '@/services/whatsapp';
import type { PublicClinicPage, PublicDoctor, WeeklyHours } from '@/types/api';

const DAY_INDEX: Record<string, number> = { MONDAY: 1, TUESDAY: 2, WEDNESDAY: 3, THURSDAY: 4, FRIDAY: 5, SATURDAY: 6, SUNDAY: 7 };

export function dayName(day: string, lang: string) {
  const base = new Date(Date.UTC(2024, 0, DAY_INDEX[day] ?? 1)); // 2024-01-01 was a Monday
  return new Intl.DateTimeFormat(lang === 'ar' ? 'ar-EG' : 'en-GB', { weekday: 'long', timeZone: 'UTC' }).format(base);
}

/** Weekly hours grouped by day, starting the week on Saturday (as clinics in the region usually do). */
export function HoursList({ hours }: { hours: WeeklyHours[] }) {
  const { i18n } = useTranslation();
  const order = ['SATURDAY', 'SUNDAY', 'MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY'];
  const byDay = order.map((d) => ({ d, blocks: hours.filter((h) => h.day === d) })).filter((x) => x.blocks.length > 0);
  return (
    <Box component="dl" sx={{ display: 'grid', gridTemplateColumns: 'auto 1fr', columnGap: 2, rowGap: 0.25, m: 0 }}>
      {byDay.map(({ d, blocks }) => (
        <Box key={d} sx={{ display: 'contents' }}>
          <Typography component="dt" variant="body2" color="text.secondary">{dayName(d, i18n.language)}</Typography>
          <Typography component="dd" variant="body2" sx={{ m: 0 }}>
            {blocks.map((b, i) => <bdi key={i} dir="ltr" style={{ marginInlineEnd: 12 }}>{b.start}–{b.end === '00:00' ? '24:00' : b.end}</bdi>)}
          </Typography>
        </Box>
      ))}
    </Box>
  );
}

export function DoctorCard({ d, currency, onBook, bookLabel }: { d: PublicDoctor; currency?: string; onBook?: (d: PublicDoctor) => void; bookLabel?: string }) {
  const { t, i18n } = useTranslation();
  const [more, setMore] = useState(false);
  const money = (v: number) => (currency ? formatMoney(v, currency, i18n.language) : String(v));
  const discounted = d.onlineDiscountPercent > 0 && d.onlinePriceMinor > 0 && d.onlinePriceMinor < d.feeMinor;
  const name = [d.title, d.name].filter(Boolean).join(' ');
  const hasMore = !!(d.bio || d.education?.length || d.services?.length || d.languages?.length || d.hours?.length);
  return (
    <Card variant="outlined">
      <CardContent>
        <Box sx={{ display: 'flex', gap: 2, alignItems: 'flex-start' }}>
          <Avatar src={d.photoUrl} alt={name} sx={{ width: 72, height: 72, bgcolor: 'primary.light', fontSize: 28 }}>
            {(d.name ?? '?').trim().charAt(0)}
          </Avatar>
          <Box sx={{ flex: 1, minWidth: 0 }}>
            <Typography variant="h4" component="h3">{name || t('publicPage.doctor')}</Typography>
            {(d.position || d.specialtyCode) && (
              <Typography color="primary.main" sx={{ fontWeight: 500 }}>
                {[d.position && t(`positions.${d.position}`), d.specialtyCode && t(`specialties.${d.specialtyCode}`, { defaultValue: d.specialtyCode })].filter(Boolean).join(' · ')}
              </Typography>
            )}
            {d.headline && <Typography variant="body2" color="text.secondary">{d.headline}</Typography>}
            {d.experienceYears != null && d.experienceYears > 0 && (
              <Typography variant="body2" color="text.secondary">{t('publicPage.experience', { count: d.experienceYears })}</Typography>
            )}
          </Box>
        </Box>
        {d.feeMinor > 0 && (
          <Box sx={{ mt: 1.5, display: 'flex', gap: 1, alignItems: 'baseline', flexWrap: 'wrap' }}>
            <Typography variant="body2" color="text.secondary">{t('payments.fee')}:</Typography>
            {discounted && <Typography variant="body2" color="text.secondary" sx={{ textDecoration: 'line-through' }}>{money(d.feeMinor)}</Typography>}
            <Typography sx={{ fontWeight: 700 }}>{money(discounted ? d.onlinePriceMinor : d.feeMinor)}</Typography>
            {discounted && <Chip size="small" color="success" icon={<LocalOfferOutlined />} label={t('directory.offChip', { percent: d.onlineDiscountPercent })} />}
          </Box>
        )}
        <Collapse in={more} unmountOnExit>
          <Stack spacing={1.5} sx={{ mt: 2 }}>
            {d.bio && <Typography variant="body2" sx={{ whiteSpace: 'pre-line' }}>{d.bio}</Typography>}
            {!!d.education?.length && <Section title={t('publicPage.education')} items={d.education} />}
            {!!d.services?.length && <Section title={t('publicPage.services')} items={d.services} chips />}
            {!!d.languages?.length && <Section title={t('publicPage.languages')} items={d.languages} chips />}
            {!!d.hours?.length && (
              <Box>
                <Typography variant="subtitle2" sx={{ display: 'flex', alignItems: 'center', gap: 0.5, mb: 0.5 }}><ScheduleOutlined fontSize="small" />{t('publicPage.hours')}</Typography>
                <HoursList hours={d.hours} />
              </Box>
            )}
          </Stack>
        </Collapse>
        <Box sx={{ display: 'flex', gap: 1, mt: 2, flexWrap: 'wrap', alignItems: 'center' }}>
          {d.bookable && onBook && <Button variant="contained" onClick={() => onBook(d)}>{bookLabel ?? t('publicPage.book')}</Button>}
          {!d.bookable && <Typography variant="body2" color="text.secondary">{t('publicPage.callToBook')}</Typography>}
          {hasMore && <Button onClick={() => setMore((m) => !m)}>{more ? t('publicPage.less') : t('publicPage.more')}</Button>}
        </Box>
      </CardContent>
    </Card>
  );
}

function Section({ title, items, chips }: { title: string; items: string[]; chips?: boolean }) {
  return (
    <Box>
      <Typography variant="subtitle2" sx={{ mb: 0.5 }}>{title}</Typography>
      {chips ? (
        <Stack direction="row" sx={{ gap: 0.75, flexWrap: 'wrap' }}>{items.map((x) => <Chip key={x} size="small" variant="outlined" label={x} />)}</Stack>
      ) : (
        <Box component="ul" sx={{ m: 0, ps: 2.5 }}>{items.map((x) => <li key={x}><Typography variant="body2">{x}</Typography></li>)}</Box>
      )}
    </Box>
  );
}

/**
 * The clinic's page exactly as patients see it. Used for the public page (/c/…), the preview before publishing,
 * and the clinic details in "Find a clinic".
 */
export function PublicClinicView({ page, onBook, countryCode = 'EG' }: { page: PublicClinicPage; onBook?: (d: PublicDoctor) => void; countryCode?: string }) {
  const { t } = useTranslation();
  const place = [page.street, page.area, page.city].filter(Boolean).join('، ');
  const specialties = [page.specialtyCode, ...(page.specialtyCodes ?? [])].filter((x, i, a): x is string => !!x && a.indexOf(x) === i);
  const wa = waLink(page.whatsapp, t('publicPage.waHello', { clinic: page.name }), countryCode);
  return (
    <Box>
      <Box sx={{
        borderRadius: 3, overflow: 'hidden', mb: 3, position: 'relative', minHeight: 140,
        bgcolor: 'primary.main', backgroundImage: page.coverUrl ? `url("${page.coverUrl}")` : undefined, backgroundSize: 'cover', backgroundPosition: 'center',
      }}>
        <Box sx={{ p: { xs: 2, sm: 3 }, pt: { xs: 6, sm: 8 }, background: 'linear-gradient(transparent, rgba(0,0,0,.6))', color: '#fff', display: 'flex', gap: 2, alignItems: 'flex-end' }}>
          <Avatar src={page.logoUrl} alt={page.name} variant="rounded"
            sx={{ width: 84, height: 84, bgcolor: '#fff', color: 'primary.main', fontSize: 34, border: '3px solid #fff' }}>
            {page.name.trim().charAt(0)}
          </Avatar>
          <Box sx={{ minWidth: 0 }}>
            <Typography variant="h2" component="h1" sx={{ color: '#fff' }}>{page.name}</Typography>
            {page.tagline && <Typography sx={{ color: 'rgba(255,255,255,.9)' }}>{page.tagline}</Typography>}
          </Box>
        </Box>
      </Box>

      <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', md: '2fr 1fr' }, gap: 3 }}>
        <Stack spacing={2} sx={{ minWidth: 0 }}>
          {specialties.length > 0 && (
            <Stack direction="row" sx={{ gap: 1, flexWrap: 'wrap' }}>
              {specialties.map((s) => <Chip key={s} color="primary" variant="outlined" label={t(`specialties.${s}`, { defaultValue: s })} />)}
            </Stack>
          )}
          {page.about && <Typography sx={{ whiteSpace: 'pre-line' }}>{page.about}</Typography>}
          <Typography variant="h3" component="h2">{t('publicPage.doctors')}</Typography>
          {page.doctors.length === 0 && <Typography color="text.secondary">{t('publicPage.noDoctors')}</Typography>}
          {page.doctors.map((d) => <DoctorCard key={d.userId} d={d} currency={page.currency} onBook={onBook} />)}
        </Stack>

        <Stack spacing={2}>
          <Card variant="outlined">
            <CardContent>
              <Stack spacing={1.5}>
                {place && (
                  <Typography sx={{ display: 'flex', gap: 1 }}><LocationOnOutlined color="action" />
                    <span>{place}{page.addressNote && <><br /><Typography component="span" variant="body2" color="text.secondary">{page.addressNote}</Typography></>}</span>
                  </Typography>
                )}
                {page.phone && (
                  <Typography sx={{ display: 'flex', gap: 1 }}><PhoneOutlined color="action" />
                    <Link href={`tel:${page.phone.replace(/[^+\d]/g, '')}`} underline="hover"><bdi dir="ltr">{page.phone}</bdi></Link>
                  </Typography>
                )}
                <Stack direction="row" sx={{ gap: 1, flexWrap: 'wrap' }}>
                  {wa && <Button variant="contained" color="success" startIcon={<WhatsApp />} href={wa} target="_blank" rel="noopener noreferrer">{t('publicPage.whatsapp')}</Button>}
                  {page.mapUrl && <Button variant="outlined" startIcon={<MapOutlined />} href={page.mapUrl} target="_blank" rel="noopener noreferrer">{t('publicPage.map')}</Button>}
                </Stack>
                {page.workingHoursNote && <Typography variant="body2" color="text.secondary">{page.workingHoursNote}</Typography>}
              </Stack>
            </CardContent>
          </Card>
          {(!!page.services?.length || !!page.facilities?.length || !!page.insurance?.length) && (
            <Card variant="outlined">
              <CardContent>
                <Stack spacing={2} divider={<Divider flexItem />}>
                  {!!page.services?.length && <Section title={t('publicPage.services')} items={page.services} chips />}
                  {!!page.facilities?.length && <Section title={t('publicPage.facilities')} items={page.facilities} chips />}
                  {!!page.insurance?.length && <Section title={t('publicPage.insurance')} items={page.insurance} chips />}
                </Stack>
              </CardContent>
            </Card>
          )}
        </Stack>
      </Box>
    </Box>
  );
}
