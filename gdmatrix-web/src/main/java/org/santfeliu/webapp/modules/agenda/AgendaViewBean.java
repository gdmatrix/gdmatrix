/*
 * GDMatrix
 *
 * Copyright (C) 2020, Ajuntament de Sant Feliu de Llobregat
 *
 * This program is licensed and may be used, modified and redistributed under
 * the terms of the European Public License (EUPL), either version 1.1 or (at
 * your option) any later version as soon as they are approved by the European
 * Commission.
 *
 * Alternatively, you may redistribute and/or modify this program under the
 * terms of the GNU Lesser General Public License as published by the Free
 * Software Foundation; either  version 3 of the License, or (at your option)
 * any later version.
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS, WITHOUT
 * WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *
 * See the licenses for the specific language governing permissions, limitations
 * and more details.
 *
 * You should have received a copy of the EUPL1.1 and the LGPLv3 licenses along
 * with this program; if not, you may find them at:
 *
 * https://joinup.ec.europa.eu/software/page/eupl/licence-eupl
 * http://www.gnu.org/licenses/
 * and
 * https://www.gnu.org/licenses/lgpl.txt
 */
package org.santfeliu.webapp.modules.agenda;

import com.google.gson.Gson;
import java.io.Serializable;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.ResourceBundle;
import javax.annotation.PostConstruct;
import javax.enterprise.context.RequestScoped;
import javax.faces.context.FacesContext;
import javax.faces.model.SelectItem;
import javax.inject.Inject;
import javax.inject.Named;
import javax.servlet.http.HttpServletRequest;
import org.apache.commons.lang.StringUtils;
import org.matrix.agenda.EventFilter;
import org.matrix.agenda.EventPlaceView;
import org.matrix.agenda.EventThemeView;
import org.matrix.agenda.EventView;
import org.matrix.agenda.SecurityMode;
import org.santfeliu.agenda.Place;
import org.santfeliu.cases.AddressDescriptionCache;
import org.santfeliu.dic.util.DictionaryUtils;
import org.santfeliu.faces.FacesUtils;
import org.santfeliu.faces.menu.model.MenuItemCursor;
import org.santfeliu.util.MatrixConfig;
import org.santfeliu.util.TextUtils;
import org.santfeliu.web.UserSessionBean;
import org.santfeliu.web.WebBean;
import org.santfeliu.web.bean.CMSAction;
import org.santfeliu.webapp.helpers.BasicSearchHelper;
import org.santfeliu.webapp.modules.kernel.RoomTypeBean;

/**
 *
 * @author blanquepa
 */
@Named
@RequestScoped
public class AgendaViewBean extends WebBean implements Serializable
{
  //Selectors
  public static final String THEMES_PROPERTY = "searchEventTheme";
  public static final String TYPES_PROPERTY =  "searchEventType";
  public static final String ROOMS_PROPERTY = "searchEventRoom";
  
  //Filters
  public static final String PERSON_FILTER_PROPERTY = "searchEventPerson";
  public static final String NAME_FILTER_PROPERTY = "searchEventPropertyName";
  public static final String VALUE_FILTER_PROPERTY = "searchEventPropertyValue"; 
  public static final String DATE_COMPARATOR_FILTER_PROPERTY = "searchDateComparator";
  public static final String START_DATE_FILTER_PROPERTY = "searchStartDate";
  public static final String END_DATE_FILTER_PROPERTY = "searchEndDate";
  public static final String SEARCH_DAYS = "searchDays";
  
  //Renders
  public static final String HEADER_DOCUMENT_PROPERTY = "header.docId";
  public static final String FOOTER_DOCUMENT_PROPERTY = "footer.docId";  
  
  //Other
  public static final String SORT_EVENT_ROOM = "sortEventRoom";  
  
  private static final String OUTCOME = "/pages/agenda/agenda_view.xhtml";

  private EventFilter eventFilter;
  private String defaultStartDate;
  private String startWeekendDate;
  private String endWeekendDate;
  private String selectedDateRange = "all";

  private final boolean groupedByMonth = true;
  
  @Inject
  ThemeTypeBean themeTypeBean;
  @Inject
  RoomTypeBean roomTypeBean;
  @Inject
  EventViewerBean eventViewerBean;
  
  private BasicSearchHelper<EventView> basicSearchHelper;
  private List<SelectItem> locations;

  @PostConstruct
  public void init()
  {
    setConfigurationFilter();
    basicSearchHelper = new BasicSearchHelper() 
    {
      @Override
      public int countResults()
      {
        try
        {
          return AgendaModuleBean.getClient().countEventsFromCache(eventFilter);
        }
        catch (Exception ex)
        {
          error(ex);
          return 0;
        }
      }

      @Override
      public List getResults(int firstResult, int maxResults)
      {
        List<EventRow> results = null;
        try
        {
          eventFilter.setFirstResult(firstResult);
          eventFilter.setMaxResults(maxResults);
          eventFilter.setIncludeMetadata(true);
          List<EventView> events = AgendaModuleBean.getClient().
            findEventViewsFromCache(eventFilter);
          results = events.stream().map(event -> new EventRow(event)).toList(); //TODO:
        }
        catch (Exception ex)
        {
          error(ex);
        }

        return results;
      }
    };
    locations = createLocationSelectItems();
  }

  public String getFilterName()
  {
    return eventFilter.getContent();
  }

  public void setFilterName(String filterName)
  {
    eventFilter.setContent(filterName);
  }

  public Date getFilterStartDate()
  {
    if (eventFilter.getStartDateTime() != null)
      return TextUtils.parseInternalDate(eventFilter.getStartDateTime());
    else
      return null;
  }

  public void setFilterStartDate(Date filterStartDate)
  {
    if (filterStartDate != null)
      eventFilter.setStartDateTime(
        TextUtils.formatDate(filterStartDate, "yyyyMMddHHmmss"));
    else
      eventFilter.setStartDateTime(defaultStartDate);    
  }
  
  public Date getFilterEndDate()
  {
    if (eventFilter.getEndDateTime() != null)
      return TextUtils.parseInternalDate(eventFilter.getEndDateTime());
    else
      return null;
  }

  public void setFilterEndDate(Date filterEndDate)
  {
    if (filterEndDate != null)
      eventFilter.setEndDateTime(
        TextUtils.formatDate(filterEndDate, "yyyyMMddHHmmss")); 
    else
      eventFilter.setEndDateTime(null);
  }  

  public String getStartWeekendDate()
  {
    return startWeekendDate;
  }

  public String getEndWeekendDate()
  {
    return endWeekendDate;
  }

  public String getDefaultStartDate()
  {
    return defaultStartDate;
  }
  
  public String getStartToday()
  {
    LocalDate today = LocalDate.now(ZoneId.systemDefault());
    return today.atStartOfDay().format(
      DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
  }
  
  public String getEndToday()
  {
    LocalDate today = LocalDate.now(ZoneId.systemDefault());
    return today.atTime(LocalTime.of(23, 59, 59)).format(
      DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
  }

  public String getSelectedDateRange()
  {
    return selectedDateRange;
  }
  
  public boolean isRenderRangeDatesButtons()
  {
    String renderRangeDatesButtons = getProperty("renderRangeDatesButtons");
    return renderRangeDatesButtons == null 
      || renderRangeDatesButtons.equalsIgnoreCase("true");
  }
  public String getSelectedTheme()
  {
    if (eventFilter.getThemeId().size() > 1)
      return "";
    else if (!eventFilter.getThemeId().isEmpty())
      return eventFilter.getThemeId().get(0);
    else
      return null;
  }

  public void setSelectedTheme(String selectedTheme)
  {
    if (!StringUtils.isBlank(selectedTheme))
    {
      eventFilter.getThemeId().clear();
      eventFilter.getThemeId().add(selectedTheme);
    }
    else
    {
      eventFilter.getThemeId().clear();
      eventFilter.getThemeId().addAll(getThemeIds());
    }
  }
  
  public String getSelectedLocation()
  {
    return eventFilter.getRoomId();
  }

  public void setSelectedLocation(String filterLocation)
  {
    eventFilter.setRoomId(filterLocation);
  }

  @Override
  public Map getProperties()
  {
    return super.getProperties();
  }

  public String getContent()
  {
    if (eventViewerBean.getEvent() != null)
      return eventViewerBean.getContent();
    else
      return OUTCOME;
  }

  @CMSAction
  public String show()
  {
    HttpServletRequest request = (HttpServletRequest)FacesContext.
      getCurrentInstance().getExternalContext().getRequest();
    
    String eventId = request.getParameter(EventViewerBean.EVENTID_PARAMETER);
    if (eventId != null)
    {
      return eventViewerBean.show();
    }
    else
    {
      String roomId = request.getParameter("roomid");
      if (roomId != null)
        eventFilter.setRoomId(roomId);

      String eventTypeId = request.getParameter("eventTypeId");
      if (eventTypeId != null && getTypeIds().contains(eventTypeId))
      {
        eventFilter.getEventTypeId().clear();
        eventFilter.getEventTypeId().add(eventTypeId);          
      }
      
      selectedDateRange = request.getParameter("daterange");

      String startDateTime = request.getParameter("startdatetime");
      if (startDateTime != null)
        eventFilter.setStartDateTime(startDateTime);

      String endDateTime = request.getParameter("enddatetime");
      if (!StringUtils.isBlank(endDateTime))
        eventFilter.setEndDateTime(endDateTime);  
      else if (endDateTime != null) //is ""
        eventFilter.setEndDateTime(null);

      String content = request.getParameter("content");
      if (content != null)
        eventFilter.setContent(content);

      String themeId = request.getParameter("themeid");
      if (themeId != null && getThemeIds().contains(themeId))   
      {
        eventFilter.getThemeId().clear();            
        eventFilter.getThemeId().add(themeId); 
      }
    }
      
    eventViewerBean.setEvent(null);
    basicSearchHelper.search();
    String template = UserSessionBean.getCurrentInstance().getTemplate();
    return "/templates/" + template + "/template.xhtml";
  }
  
  public int getPageSize()
  {
    return basicSearchHelper.getPageSize();
  }

  public List<EventRow> getRows()
  {
    return basicSearchHelper.getRows();
  }

  public void clearFilters()
  {
    setConfigurationFilter(); // Reset base filter
    search();
  }
  
  public List<String> getThemeIds()
  {
    MenuItemCursor selectedMenuItem
      = UserSessionBean.getCurrentInstance().getSelectedMenuItem();    
    return selectedMenuItem.getMultiValuedProperty(THEMES_PROPERTY);
  }
  
  public List<String> getTypeIds()
  {
    MenuItemCursor selectedMenuItem
      = UserSessionBean.getCurrentInstance().getSelectedMenuItem();    
    return selectedMenuItem.getMultiValuedProperty(TYPES_PROPERTY);
  }  
  
  public List<String> getRoomIds()
  {
    MenuItemCursor selectedMenuItem
      = UserSessionBean.getCurrentInstance().getSelectedMenuItem();    
    return selectedMenuItem.getMultiValuedProperty(ROOMS_PROPERTY);
  }    
   
  public List<SelectItem> getThemes()
  {
    List<SelectItem> themes = themeTypeBean.getSelectItems(getThemeIds());
    if (themes != null)
    {
      String symbol = String.valueOf((char) 0x24CC);
      for (SelectItem theme : themes)
      {
        if (theme != null && theme.getLabel() != null)
        {
          theme.setLabel(theme.getLabel().replace(symbol, ""));
        }
      }     
    }
    return themes;
  }
  
  public List<SelectItem> getLocations()
  {
    return locations;
  }
  
  public void search()
  {
    basicSearchHelper.search();
  }

  private void setConfigurationFilter()
  {
    eventFilter = new EventFilter();
      
    eventFilter.getThemeId().clear();
    eventFilter.getThemeId().addAll(getThemeIds());
    
    eventFilter.getEventTypeId().clear();
    eventFilter.getEventTypeId().addAll(getTypeIds());
    
    String personId = getProperty(PERSON_FILTER_PROPERTY);
    if (personId != null)
      eventFilter.setPersonId(personId);
    
    //Start date
    String startDate = getProperty(START_DATE_FILTER_PROPERTY);
    if (StringUtils.isBlank(startDate))
    {
      defaultStartDate = TextUtils.formatDate(
        new Date(), "yyyyMMddHHmmss");
      eventFilter.setStartDateTime(defaultStartDate);
    }
    else
    {
      if (startDate.length() == 8)
        startDate = startDate + "000000";
      defaultStartDate = startDate;
      String searchDays = getProperty(SEARCH_DAYS);
      if (searchDays != null)
      {
        Integer intDays = Integer.valueOf(searchDays);
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.DATE, 0 - intDays);
        Date minDate = cal.getTime();
        Date sDate = TextUtils.parseInternalDate(startDate);
        if (minDate.after(sDate))
        {
          String startDT = TextUtils.formatDate(minDate, "yyyyMMdd") + "000000";
          eventFilter.setStartDateTime(startDT);
        }
        else
          eventFilter.setStartDateTime(startDate);
      }
      else
        eventFilter.setStartDateTime(startDate);
    }
    
    //Date comparator
    String dateComparator = getProperty(DATE_COMPARATOR_FILTER_PROPERTY);
    if (!StringUtils.isBlank(dateComparator))
      eventFilter.setDateComparator(dateComparator);
    
    //End date
    String endDate = getProperty(END_DATE_FILTER_PROPERTY);
    if (!StringUtils.isBlank(endDate))
      eventFilter.setEndDateTime(endDate.substring(0, 8) + "235959");
    else
      eventFilter.setEndDateTime(null);
    
    //Dynamic properties
    List<String> propNames = 
      getSelectedMenuItem().getMultiValuedProperty(NAME_FILTER_PROPERTY);
    List<String> propValues = 
      getSelectedMenuItem().getMultiValuedProperty(VALUE_FILTER_PROPERTY);  
    if (propNames != null && !propNames.isEmpty())
    {
      for (int i = 0; i < propNames.size(); i++)
      {
        String propName = propNames.get(i);
        String propValue = propValues.get(i);
        DictionaryUtils.addProperty(eventFilter.getProperty(), propName, 
          propValue);
      }    
    }

    eventFilter.setSecurityMode(SecurityMode.FILTERED);
    
    LocalDate today = LocalDate.now(ZoneId.systemDefault());
    
    LocalDate saturday = today.getDayOfWeek() == DayOfWeek.SUNDAY ? 
      today.minusDays(1) : 
      today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY));

    LocalDate sunday = saturday.plusDays(1);

    LocalDateTime startWeekend = saturday.atStartOfDay(); // 00:00:00
    LocalDateTime endWeekend = sunday.atTime(LocalTime.of(23, 59, 59));

    startWeekendDate = 
      startWeekend.format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
    endWeekendDate = 
      endWeekend.format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
  }
  
  //Header & footer methods
  public String getHeaderURL()
  {
    return getURL(getProperty(HEADER_DOCUMENT_PROPERTY));
  }

  public String getFooterURL()
  {
    return getURL(getProperty(FOOTER_DOCUMENT_PROPERTY));
  }
  
  public class EventRow
  {
    private final String eventId;
    private final String eventTypeId;
    private final String eventTypeName;
    private final String summary;
    private final String startDateTime;
    private final String endDateTime;
    private final LocalDateTime startLocalDate;
    private final LocalDateTime endLocalDate;
    private String location = "";
    private String themes = "";

    public EventRow(EventView eventView)
    {
      this.eventId = eventView.getEventId();
      this.summary = eventView.getSummary();
      this.eventTypeId = eventView.getEventTypeId();
      this.eventTypeName = eventView.getEventTypeName();
      this.startDateTime = eventView.getStartDateTime();
      this.endDateTime = eventView.getEndDateTime();
      DateTimeFormatter format = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
      startLocalDate = LocalDateTime.parse(startDateTime, format);
      endLocalDate = LocalDateTime.parse(endDateTime, format);
      if (!eventView.getPlaces().isEmpty())
      {
        for (EventPlaceView eventPlaceView : eventView.getPlaces())
        {
          Place place = new Place(eventPlaceView);
          location = place.getDescription();
        }
      }
      if (!eventView.getThemes().isEmpty())
      {
        for (EventThemeView theme : eventView.getThemes())
        {
          if (theme.getThemeId() != null)
          {
            themes = themes + ", " + theme.getThemeId();
          }
        }
      }
    }

    public String getEventId()
    {
      return eventId;
    }

    public String getEventTypeId()
    {
      return eventTypeId;
    }

    public String getEventTypeName()
    {
      return eventTypeName;
    }

    public String getSummary()
    {
      return summary;
    }

    public String getStartDateTime()
    {
      return startDateTime;
    }

    public String getEndDateTime()
    {
      return endDateTime;
    }

    public LocalDateTime getStartLocalDate()
    {
      return startLocalDate;
    }

    public LocalDateTime getEndLocalDate()
    {
      return endLocalDate;
    }

    public String getLocation()
    {
      return location;
    }

    public String getThemes()
    {
      return themes;
    }

    public String getJsonParameters()
    {
      Map<String, String> params = new HashMap();
      params.put("eventid", eventId);
      return new Gson().toJson(params);
    }

  }

  //Group by month functions
  public boolean isGroupedByMonth()
  {
    String isGroupedProp = getProperty("groupByMonth");
    if (isGroupedProp != null)
    {
      return Boolean.parseBoolean(isGroupedProp);
    }
    return groupedByMonth;
  }

  public boolean isFirstOfMonth(int index)
  {
    List<EventRow> currentRows = getRows();
    if (currentRows == null || index < 0 || index >= currentRows.size())
      return false;

    if (index == 0)
      return true;

    EventRow current = currentRows.get(index);
    EventRow previous = currentRows.get(index - 1);

    if (current.getStartLocalDate() == null || previous.getStartLocalDate() == null)
      return false;
    
    LocalDateTime currentStartDate = current.getStartLocalDate();
    LocalDateTime previousStartDate = previous.getStartLocalDate();

    return !currentStartDate.getMonth().equals(previousStartDate.getMonth())
      || currentStartDate.getYear() != previousStartDate.getYear();
  }
  
  private List<SelectItem> createLocationSelectItems()
  {
    List<SelectItem> result;
  
    List roomIdList = getRoomIds();
    if (roomIdList.isEmpty())
      return null;
    else
      result = roomTypeBean.getSelectItems(roomIdList);

    if (!result.isEmpty())
    {
      for (SelectItem item : result)
      {
        String id = (String)item.getValue();
        String label = item.getLabel();
        if (label.equals(id)) 
        { 
          //is not a room, is probably an address
          if (!StringUtils.isBlank(id))
          {
            String description = null;
            if (id.contains("\"") && id.endsWith("\""))
            {
              int idx = id.indexOf("\"");
              int lastIdx = id.lastIndexOf("\"");
              description = id.substring(idx + 1, lastIdx);
            }
            else
            {
              description =
                AddressDescriptionCache.getInstance().getAddressDescription(id);
            }

            if (description != null)
            {
              if (description.equals("NOT_FOUND"))
              {
                ResourceBundle bundle = ResourceBundle.getBundle(
                  "org.santfeliu.web.resources.MessageBundle", getLocale());
                description = bundle.getString(description) + " (" + id + ")";
              }
              item.setLabel(description);
              item.setDescription(description);
            }
          }
        }
      }
    }

    String sort = getProperty(SORT_EVENT_ROOM);
    if (sort != null && !"false".equals(sort))
      result = FacesUtils.sortSelectItems(result);

    return result;
  }  
  
  private String getURL(String docId)
  {
    String url = null;
    if (docId != null && !"none".equals(docId))
    {
      url = getConnectionBase() + "/documents/" + docId;
    }
    return url;    
  }
  
  private String getConnectionBase()
  {
    return "http://localhost:" +
      MatrixConfig.getProperty("org.santfeliu.web.defaultPort") +
      getContextPath();
  }      
   
}
