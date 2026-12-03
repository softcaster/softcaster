package org.softcaster.core.data;

import java.io.Serializable;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import java.util.Objects;

@Entity
@Table(name = "holiday")
@SuppressWarnings("PersistenceUnitPresent")

public class Holiday implements Serializable {

    @Id
    @SequenceGenerator(name = "holiday_seq", sequenceName = "holiday_s", allocationSize = 1)
    @GeneratedValue(strategy = GenerationType.AUTO, generator = "holiday_seq")
    @Column(name = "id_holiday", columnDefinition = "INTEGER")
    private Integer idHoliday;

    @Column(name = "calendar", insertable = false, updatable = false)
    private Integer calendar;

    @Column(name = "holiday_day")
    private Short holidayDay;

    @Column(name = "holiday_month")
    private Short holidayMonth;

    /**
     * Anno della festivita': null = ogni anno (date fisse che non si spostano,
     * es. 25/12 TARGET); valorizzato = solo in quell'anno (feste mobili e
     * festivita' spostate dal fine settimana).
     */
    @Column(name = "holiday_year")
    private Short holidayYear;

    @Column(name = "description")
    private String description;

    public Integer getIdHoliday() {
        return idHoliday;
    }

    public void setIdHoliday(Integer idHoliday) {
        this.idHoliday = idHoliday;
    }

    public Short getHolidayDay() {
        return holidayDay;
    }

    public void setHolidayDay(Short holidayDay) {
        this.holidayDay = holidayDay;
    }

    public Short getHolidayMonth() {
        return holidayMonth;
    }

    public void setHolidayMonth(Short holidayMonth) {
        this.holidayMonth = holidayMonth;
    }

    public Short getHolidayYear() {
        return holidayYear;
    }

    public void setHolidayYear(Short holidayYear) {
        this.holidayYear = holidayYear;
    }

    /**
     * true se la festivita' cade in date: stesso giorno e mese, e stesso anno
     * se la festivita' ne ha uno.
     */
    public boolean isOn(java.time.LocalDate date) {
        return date != null && holidayDay != null && holidayMonth != null
                && holidayDay == date.getDayOfMonth()
                && holidayMonth == date.getMonthValue()
                && (holidayYear == null || holidayYear == date.getYear());
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Holiday h)) {
            return false;
        }
        return Objects.equals(calendar, h.calendar)
                && Objects.equals(holidayDay, h.holidayDay)
                && Objects.equals(holidayMonth, h.holidayMonth)
                && Objects.equals(holidayYear, h.holidayYear);
    }

    @Override
    public int hashCode() {
        return Objects.hash(calendar, holidayDay, holidayMonth, holidayYear);
    }

    /**
     * @return the calendar
     */
    public Integer getCalendar() {
        return calendar;
    }

    /**
     * @param calendar the idCalendar to set
     */
    public void setCalendar(Integer calendar) {
        this.calendar = calendar;
    }

    /**
     * @return the description
     */
    public String getDescription() {
        return description;
    }

    /**
     * @param description the description to set
     */
    public void setDescription(String description) {
        this.description = description;
    }

}
