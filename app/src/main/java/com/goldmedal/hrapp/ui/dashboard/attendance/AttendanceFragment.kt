package com.goldmedal.hrapp.ui.dashboard.attendance

import android.app.DatePickerDialog
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.databinding.DataBindingUtil
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Observer
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import com.bumptech.glide.Glide
import com.goldmedal.hrapp.R
import com.goldmedal.hrapp.common.ApiStageListener
import com.goldmedal.hrapp.common.HexColors
import com.goldmedal.hrapp.data.CalendarObj
import com.goldmedal.hrapp.data.adapters.CustomLegendAdapter
import com.goldmedal.hrapp.data.db.entities.GetAllAttendanceData
import com.goldmedal.hrapp.data.db.entities.GetCurrentAttendanceData
import com.goldmedal.hrapp.databinding.AttendanceFragmentBinding
import com.goldmedal.hrapp.util.*
import com.prolificinteractive.materialcalendarview.CalendarDay
import com.prolificinteractive.materialcalendarview.MaterialCalendarView
import com.prolificinteractive.materialcalendarview.OnDateSelectedListener
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.threeten.bp.LocalDate
import org.threeten.bp.Month
import java.text.SimpleDateFormat
import java.util.*

@AndroidEntryPoint
class AttendanceFragment : Fragment(),  OnDateSelectedListener, ApiStageListener<Any> {
    private val viewModel: AttendanceViewModel by viewModels()

    var widget: MaterialCalendarView? = null
    private lateinit var attFragmentBinding: AttendanceFragmentBinding

    private lateinit var adapter: CustomLegendAdapter
    private var attendanceData: List<GetAllAttendanceData>? = null
    private var currentAttendanceData: List<GetCurrentAttendanceData>? = null
    private var minimumDate: Long = 0
    private var maximumDate: Long = 0

    companion object {
         const val TAG_ABSENT = "ABSENT"
         const val TAG_PRESENT = "PRESENT"
         const val TAG_HALF_DAY = "HALF DAY"
         const val TAG_HOLIDAY = "HOLIDAY"
         const val TAG_WEEKEND = "WEEKEND"
         const val TAG_CHECKOUT_MISSING = "CHECKOUT MISSING"
         const val TAG_OUTDOOR_REQUEST = "OUTDOOR REQUEST"

         const val TAG_PUNCH_TYPE_MOBILE  = "MOBILE"
         const val TAG_CHECKOUT_BIOMETRIC = "BIOMETRIC"
         const val TAG = "AttendanceFragment"
    }

    override fun onCreateView(
            inflater: LayoutInflater, container: ViewGroup?,
            savedInstanceState: Bundle?
    ): View {
        attFragmentBinding = DataBindingUtil.inflate(inflater, R.layout.attendance_fragment, container, false)
        return attFragmentBinding.root
    }

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        super.onActivityCreated(savedInstanceState)
        attFragmentBinding.viewmodel = viewModel

        viewModel.apiListener = this
        widget = view?.findViewById(R.id.calendarView)

        widget?.setOnDateChangedListener(this)
        widget?.showOtherDates = MaterialCalendarView.SHOW_ALL

        val instance = LocalDate.now()
        widget?.setSelectedDate(instance)

        val min = LocalDate.of(instance.year - 2, Month.JANUARY, 1)
        val max = LocalDate.of(instance.year, Month.DECEMBER, 31)

        minimumDate = (instance.year - 2).toLong()
        maximumDate = (instance.year).toLong()

        val formatDate = formatDateString(instance.toString(),"yyyy-MM-dd","dd/MM/yyyy")
        attFragmentBinding.textViewDate.text =  formatDate

        widget?.state()?.edit()?.setMinimumDate(min)?.setMaximumDate(max)?.commit()

        widget?.addDecorators(
                HighlightWeekendsDecorator()
        )
        widget?.invalidateDecorators()

        val calendar = Calendar.getInstance()
        val today = calendar.time

        calendar.add(Calendar.YEAR, -2)
        val previous = calendar.time

        viewModel.strStartDate = previous.toString("yyyy-MM-dd")
        viewModel.strEndDate = today.toString("yyyy-MM-dd")

        val attInfo: ArrayList<String> = ArrayList<String>()
        attInfo.add("Present")
        attInfo.add("Absent")
        attInfo.add("Half Day")
        attInfo.add("Missed Punch")
        attInfo.add("Holiday")

        val colors: ArrayList<HexColors> = ArrayList<HexColors>()
        colors.add(HexColors("#228B22")) //Green
        colors.add(HexColors("#AD160F")) //Red
        colors.add(HexColors("#2577E7")) //Blue
        colors.add(HexColors("#ff9922")) //Yellow
        colors.add(HexColors("#ffaa66cc")) //Purple

        adapter = CustomLegendAdapter(colors, attInfo)
        attFragmentBinding.recyclerViewLegends.adapter = adapter
        attFragmentBinding.recyclerViewLegends.layoutManager = GridLayoutManager(activity, 3)

        viewModel.getLoggedInUser().observe(viewLifecycleOwner) { user ->
            if (user != null) {
                viewModel.userId = user.UserID
                attFragmentBinding.textViewEmployeeName.text = user.EmployeeFullName

                val avatar =
                    if (user.Genderid.equals("1")) R.drawable.male_avatar else R.drawable.female_avatar

                Glide.with(this)
                    .load(user.ProfilePicture)
                    .fitCenter()
                    .placeholder(avatar)
                    .into(attFragmentBinding.imgProfilePic)

                viewLifecycleOwner.lifecycleScope.launch {
                    attFragmentBinding.progressBar.start()
                    val attendance = viewModel.attendanceData.await()

                    attendance.observe(viewLifecycleOwner) {
                        attFragmentBinding.progressBar.stop()
                        if (it != null) {
                            attendanceData = it
                            viewLifecycleOwner.lifecycleScope.launch {
                                setDecorator(it)
                                setPreviousAddress(
                                    it,
                                    CalendarDay.today().date
                                )
                            }
                        }
                    }
                }
            }
        }

        attFragmentBinding.textViewDate.setOnClickListener {
            val c = Calendar.getInstance()
            val c1 = Calendar.getInstance()

            val mYear = c.get(Calendar.YEAR)
            val mMonth = c.get(Calendar.MONTH)
            val mDay = c.get(Calendar.DAY_OF_MONTH)

            val datePickerDialog = DatePickerDialog(requireContext(),
                    { view, year, monthOfYear, dayOfMonth ->

                        val selectedDate = CalendarDay.from(year, monthOfYear + 1, dayOfMonth)
                        attFragmentBinding.calendarView.selectedDate = selectedDate
                        attFragmentBinding.calendarView.setCurrentDate(selectedDate, true)

                        val formattedSelectedDate = formatDateString(selectedDate.date.toString(),"yyyy-MM-dd","dd/MM/yyyy")
                        attFragmentBinding.textViewDate.text = formattedSelectedDate

                        if (selectedDate.equals(CalendarDay.today())) {
                            logDebug(TAG) { "same date - -- $selectedDate -- - ${CalendarDay.today()}" }
                            viewModel.currentAttendance()
                        } else {
                            logDebug(TAG) { "diff date - -- $selectedDate -- - ${CalendarDay.today()}" }
                            attendanceData?.let { setPreviousAddress(it, selectedDate.date) }
                        }

                    }, mYear, mMonth, mDay)


            logDebug(TAG) {"min max date - - - " + (mYear - 2).toLong() + " - - - " + (mYear).toLong() }

            c.set(Calendar.MONTH, 0)
            c.set(Calendar.DAY_OF_MONTH, 1)
            c.set(Calendar.YEAR, mYear - 2)
            datePickerDialog.datePicker.minDate = c.timeInMillis

            c1.set(Calendar.MONTH, 11)
            c1.set(Calendar.DAY_OF_MONTH, 31)
            c1.set(Calendar.YEAR, mYear)
            datePickerDialog.datePicker.maxDate = c1.timeInMillis

            datePickerDialog.show()
        }
    }

    override fun onStarted(callFrom: String) {
        attFragmentBinding.progressBar.start()
    }

    override fun onSuccess(_object: List<Any?>, callFrom: String) {

        attFragmentBinding.progressBar.stop()
        if (callFrom == "today_attendance") {
            if (_object != null) {
                logDebug(TAG) { "object current ${_object.size}" }
                currentAttendanceData = _object as? List<GetCurrentAttendanceData>
                currentAttendanceData?.let {
                    setCurrentAddress(it)
                }
            }
        }
    }

    override fun onError(message: String, callFrom: String, isNetworkError: Boolean) {
        attFragmentBinding.progressBar.stop()

        if (callFrom == "today_attendance") {
            viewModel.getCurrentAttendanceDataDetail().observe(viewLifecycleOwner, Observer { data ->
                logDebug(TAG) { "today_attendance Msg - - - -" + data.size }
                if (!data.isNullOrEmpty()) {
                    setCurrentAddress(data)
                }
            })

            if(isNetworkError){
                attFragmentBinding.rootLayout.snackbar(message)
            }
        }
    }

    private fun setCurrentAddress(currentAttendanceData: List<GetCurrentAttendanceData?>) {
        if (currentAttendanceData.isNullOrEmpty()) return
        val firstItem = currentAttendanceData[0] ?: return

        activity?.let {
            widget?.addDecorators(CurrentDayDecorator(activity, CalendarDay.today(), firstItem.status ?: TAG_HOLIDAY))
        }

        attFragmentBinding.txtPunchTime.text = firstItem.FirstIn
        attFragmentBinding.txtPunchOutTime.text = firstItem.LastOut

        //Check First PunchType
        if (firstItem.FirstInPunchType.equals(TAG_PUNCH_TYPE_MOBILE, ignoreCase = true)) {
            attFragmentBinding.txtPunchLocation.text = getAddressFromLatLong(context, firstItem.FirstInLatitude?.toDoubleOrNull() ?: 0.0,
                    firstItem.FirstInLongitude?.toDoubleOrNull() ?: 0.0)
        } else{
            attFragmentBinding.txtPunchLocation.text = firstItem.FirstInLocation
        }

        //Check Last PunchType
        if (firstItem.LastOutPunchType.equals(TAG_PUNCH_TYPE_MOBILE, ignoreCase = true)) {
            attFragmentBinding.txtPunchOutLocation.text = getAddressFromLatLong(context, firstItem.LastOutLatitude?.toDoubleOrNull() ?: 0.0,
                    firstItem.LastOutLongitude?.toDoubleOrNull() ?: 0.0)
        } else{
            attFragmentBinding.txtPunchOutLocation.text = firstItem.LastOutLocation
        }

        attFragmentBinding.txtWorkingHrs.text = (firstItem.TotalHours ?: "") + " of working hours"
        attFragmentBinding.scrollView.post {
            attFragmentBinding.scrollView.fullScroll(View.FOCUS_DOWN)
        }
    }

    private fun setPreviousAddress(prevAttendanceData: List<GetAllAttendanceData?>, selectedDate: LocalDate) {
        val parser = SimpleDateFormat("yyyy-MM-dd",Locale.getDefault())
        val formatter = SimpleDateFormat("dd-MM-yyyy",Locale.getDefault())
        val formattedDate = formatter.format(parser.parse(selectedDate.toString()))
        logDebug(TAG) { "formattedDate - - - $formattedDate" }

        val prevAttendanceObj = prevAttendanceData.filter {
            (it?.DisplayDate ?: "-").contains(formattedDate.toString())
        }
        logDebug(TAG) { "prev - - - $prevAttendanceObj" }

        if (prevAttendanceObj.isNullOrEmpty()) {
            attFragmentBinding.txtPunchTime.text = "-"
            attFragmentBinding.txtPunchOutTime.text = "-"

            attFragmentBinding.txtPunchLocation.text = "-"
            attFragmentBinding.txtPunchOutLocation.text = "-"
        } else {
            attFragmentBinding.txtPunchTime.text =  prevAttendanceObj[0]?.FirstIn
            attFragmentBinding.txtPunchOutTime.text =  prevAttendanceObj[0]?.LastOut

            //Check First PunchType
            if (prevAttendanceObj[0]?.FirstInPunchType.equals(TAG_PUNCH_TYPE_MOBILE, ignoreCase = true)) {
                attFragmentBinding.txtPunchLocation.text = getAddressFromLatLong(context, prevAttendanceObj[0]?.FirstInLatitude?.toDoubleOrNull() ?: 0.0,
                        prevAttendanceObj[0]?.FirstInLongitude?.toDoubleOrNull() ?: 0.0)
            } else{
                attFragmentBinding.txtPunchLocation.text = prevAttendanceObj[0]?.FirstInLocation
            }

            //Check Last PunchType
            if (prevAttendanceObj[0]?.LastOutPunchType.equals(TAG_PUNCH_TYPE_MOBILE, ignoreCase = true)) {
                attFragmentBinding.txtPunchOutLocation.text = getAddressFromLatLong(context, prevAttendanceObj[0]?.LastOutLatitude?.toDoubleOrNull() ?: 0.0,
                        prevAttendanceObj[0]?.LastOutLongitude?.toDoubleOrNull() ?: 0.0)
            } else{
                attFragmentBinding.txtPunchOutLocation.text = prevAttendanceObj[0]?.LastOutLocation
            }

            attFragmentBinding.txtWorkingHrs.text = prevAttendanceObj[0]?.TotalHours + " of working hours"
        }
    }

    override fun onDateSelected(
            widget: MaterialCalendarView,
            date: CalendarDay,
            selected: Boolean) {
        //If you change a decorate, you need to invalidate decorators

        widget.invalidateDecorators()

        val formatDate = formatDateString(date.date.toString(),"yyyy-MM-dd","dd/MM/yyyy")
        attFragmentBinding.textViewDate.text = formatDate

        //  - - - - - - Hit api for current attendance data - - - - - -
        if (date == CalendarDay.today()) {
            logDebug(TAG) { "same date - -- $date -- - ${CalendarDay.today()}" }
            viewModel.currentAttendance()
        } else {
            logDebug(TAG) { "diff date - -- $date -- - ${CalendarDay.today()}" }
            attendanceData?.let {

                setPreviousAddress(it, date.date)
                attFragmentBinding.scrollView.post {
                    attFragmentBinding.scrollView.fullScroll(View.FOCUS_DOWN)
                }
            }
        }
    }

    private suspend fun setDecorator(data: List<GetAllAttendanceData>) {
        //CPU intensive task so run it on the Default dispatcher
        withContext(Dispatchers.Default) {
            val calendarDays = ArrayList<CalendarObj>()

            for (item in data) {
                var current: String? = item.DisplayDate
                logDebug(TAG) { "Current - - - $current" }

                if (current.isNullOrEmpty()) {
                    current = "10-01-2020"
                }

                val dateParts = current.split("-")
                if (dateParts.size >= 3) {
                    val day = dateParts[0].toIntOrNull()
                    val month = dateParts[1].toIntOrNull()
                    val year = dateParts[2].toIntOrNull()
                    if (day != null && month != null && year != null) {
                        val obj = CalendarObj().apply {
                            days = day
                            this.month = month
                            this.year = year
                            status = item.status
                        }
                        logDebug(TAG) { "date obj  - - - " + obj.days + "- - - -" + obj.month + "- - - -" + obj.year + " - - - - " + obj.status }
                        calendarDays.add(obj)
                    }
                }
            }

            val calAbsent: MutableList<CalendarDay> = ArrayList()
            val calPresent: MutableList<CalendarDay> = ArrayList()
            val halfDay: MutableList<CalendarDay> = ArrayList()
            val holiday: MutableList<CalendarDay> = ArrayList()
            val punchMiss: MutableList<CalendarDay> = ArrayList()

            //Weekend
            //Absent
            //Present
            //Holiday
            //Checkout Missing
            //Half Day

            for (i in calendarDays.indices) {
                when {
                    calendarDays[i].status.equals(TAG_ABSENT, ignoreCase = true) -> {
                        calAbsent.add(CalendarDay.from(LocalDate.of(calendarDays[i].year, calendarDays[i].month, calendarDays[i].days)))
                    }
                    calendarDays[i].status.equals(TAG_PRESENT, ignoreCase = true) -> {
                        calPresent.add(CalendarDay.from(LocalDate.of(calendarDays[i].year, calendarDays[i].month, calendarDays[i].days)))
                    }
                    calendarDays[i].status.equals(TAG_HALF_DAY, ignoreCase = true) -> {
                        halfDay.add(CalendarDay.from(LocalDate.of(calendarDays[i].year, calendarDays[i].month, calendarDays[i].days)))
                    }
                    calendarDays[i].status.equals(TAG_HOLIDAY, ignoreCase = true) -> {
                        holiday.add(CalendarDay.from(LocalDate.of(calendarDays[i].year, calendarDays[i].month, calendarDays[i].days)))
                    }
                    calendarDays[i].status.equals(TAG_WEEKEND, ignoreCase = true) -> {
                        //holiday.add(CalendarDay.from(LocalDate.of(calendarDays[i].year, calendarDays[i].month, calendarDays[i].days)))
                    }
                    calendarDays[i].status.equals(TAG_CHECKOUT_MISSING, ignoreCase = true) -> {
                        punchMiss.add(CalendarDay.from(LocalDate.of(calendarDays[i].year, calendarDays[i].month, calendarDays[i].days)))
                    }
                    calendarDays[i].status.equals(TAG_OUTDOOR_REQUEST, ignoreCase = true) -> {
                        calPresent.add(CalendarDay.from(LocalDate.of(calendarDays[i].year, calendarDays[i].month, calendarDays[i].days)))
                    }
                    else -> {
                        holiday.add(CalendarDay.from(LocalDate.of(calendarDays[i].year, calendarDays[i].month, calendarDays[i].days)))
                    }
                }
            }

            // Since we are updating the UI, do the operation on the Main dispatcher
            withContext(Dispatchers.Main) {
                this@AttendanceFragment.widget?.addDecorator(EventDecorator(activity, calPresent, 0))
                this@AttendanceFragment.widget?.addDecorator(EventDecorator(activity,  calAbsent, 1))
                this@AttendanceFragment.widget?.addDecorator(EventDecorator(activity,  halfDay, 2))
                this@AttendanceFragment.widget?.addDecorator(EventDecorator(activity,  punchMiss, 3))
                this@AttendanceFragment.widget?.addDecorator(EventDecorator(activity,  holiday, 4))
            }
        }
    }

    override fun onValidationError(message: String, callFrom: String) {}
}