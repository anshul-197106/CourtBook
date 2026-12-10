package com.courtbook.app

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.courtbook.app.ui.theme.CourtError
import com.courtbook.app.ui.theme.CourtGold
import com.courtbook.app.ui.theme.CourtGreen
import com.courtbook.app.ui.theme.CourtInk
import com.courtbook.app.ui.theme.CourtLightGreen
import com.courtbook.app.ui.theme.CourtPage
import com.courtbook.app.ui.theme.CourtbookTheme
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class Venue(
    val id: String = "",
    val name: String = "",
    val sport: String = "",
    val location: String = "",
    val price: Long = 0,
    val rating: String = "New",
    val ownerId: String = "",
    val description: String = "",
    val active: Boolean = true
)

data class CourtUser(
    val uid: String = "",
    val name: String = "",
    val email: String = "",
    val role: String = "PLAYER"
)

data class CourtBooking(
    val id: String = "",
    val venueId: String = "",
    val venueName: String = "",
    val ownerId: String = "",
    val userId: String = "",
    val date: String = "",
    val time: String = "",
    val price: Long = 0,
    val status: String = "CONFIRMED",
    val paymentStatus: String = "PAY_AT_VENUE",
    val slotKey: String = "",
    val createdAt: Long = 0L
)

private enum class AppTab(val label: String, val iconRes: Int) {
    EXPLORE("Explore", R.drawable.ic_nav_explore),
    BOOKINGS("Bookings", R.drawable.ic_nav_bookings),
    OWNER("Owner", R.drawable.ic_nav_owner),
    PROFILE("Profile", R.drawable.ic_nav_profile)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CourtbookTheme {
                AuthGate()
            }
        }
    }
}

@Composable
fun CourtBookApp(
    firebaseUser: FirebaseUser,
    onSignedOut: () -> Unit
) {
    val db = remember { FirebaseFirestore.getInstance() }
    var profile by remember(firebaseUser.uid) { mutableStateOf<CourtUser?>(null) }
    var loading by remember(firebaseUser.uid) { mutableStateOf(true) }
    var missingProfile by remember(firebaseUser.uid) { mutableStateOf(false) }
    var loadError by remember(firebaseUser.uid) { mutableStateOf("") }
    var reloadTrigger by remember { mutableIntStateOf(0) }

    LaunchedEffect(firebaseUser.uid, reloadTrigger) {
        loading = true
        loadError = ""
        missingProfile = false
        db.collection("users").document(firebaseUser.uid).get()
            .addOnSuccessListener { doc ->
                if (doc.exists()) {
                    profile = CourtUser(
                        uid = firebaseUser.uid,
                        name = doc.getString("name") ?: "CourtBook User",
                        email = doc.getString("email") ?: firebaseUser.email.orEmpty(),
                        role = doc.getString("role") ?: "PLAYER"
                    )
                } else {
                    missingProfile = true
                }
                loading = false
            }
            .addOnFailureListener {
                loadError = it.localizedMessage ?: "Could not load your profile."
                loading = false
            }
    }

    when {
        loading -> CenterLoading()

        profile != null -> {
            MainApp(
                user = profile!!,
                db = db,
                onLogout = onSignedOut,
                onAccountDeleted = onSignedOut
            )
        }

        missingProfile -> {
            CompleteProfileScreen(
                firebaseUser = firebaseUser,
                db = db,
                onCompleted = { createdProfile ->
                    profile = createdProfile
                    missingProfile = false
                },
                onSignOut = onSignedOut
            )
        }

        else -> {
            Surface(modifier = Modifier.fillMaxSize(), color = CourtPage) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .systemBarsPadding()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        loadError.ifBlank { "Unable to load account." },
                        color = MaterialTheme.colorScheme.error
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(onClick = { reloadTrigger++ }) {
                            Text("Retry")
                        }
                        Button(
                            onClick = onSignedOut,
                            colors = ButtonDefaults.buttonColors(containerColor = CourtGreen)
                        ) {
                            Text("Sign out")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompleteProfileScreen(
    firebaseUser: FirebaseUser,
    db: FirebaseFirestore,
    onCompleted: (CourtUser) -> Unit,
    onSignOut: () -> Unit
) {
    var name by remember { mutableStateOf(firebaseUser.displayName.orEmpty()) }
    var role by remember { mutableStateOf("PLAYER") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    Surface(modifier = Modifier.fillMaxSize(), color = CourtPage) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                "Finish setup",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = CourtInk
            )
            Text(
                "Complete your CourtBook profile to continue.",
                color = Color.Gray
            )
            Spacer(Modifier.height(20.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Full name") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            Spacer(Modifier.height(14.dp))
            Text("Account type", fontWeight = FontWeight.SemiBold, color = CourtInk)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilterChip(
                    selected = role == "PLAYER",
                    onClick = { role = "PLAYER" },
                    label = { Text("Player") }
                )
                FilterChip(
                    selected = role == "OWNER",
                    onClick = { role = "OWNER" },
                    label = { Text("Venue owner") }
                )
            }
            if (error.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(error, color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = {
                    val trimmedName = name.trim()
                    if (trimmedName.length < 2) {
                        error = "Enter your full name."
                        return@Button
                    }
                    busy = true
                    error = ""
                    val email = firebaseUser.email.orEmpty()
                    val data = hashMapOf(
                        "uid" to firebaseUser.uid,
                        "name" to trimmedName,
                        "email" to email,
                        "role" to role,
                        "createdAt" to System.currentTimeMillis()
                    )
                    db.collection("users").document(firebaseUser.uid).set(data)
                        .addOnSuccessListener {
                            busy = false
                            onCompleted(
                                CourtUser(
                                    uid = firebaseUser.uid,
                                    name = trimmedName,
                                    email = email,
                                    role = role
                                )
                            )
                        }
                        .addOnFailureListener { e ->
                            busy = false
                            error = e.localizedMessage ?: "Could not save profile."
                        }
                },
                enabled = !busy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = CourtGreen)
            ) {
                if (busy) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = Color.White)
                } else {
                    Text("Continue")
                }
            }
            Spacer(Modifier.height(8.dp))
            TextButton(
                onClick = onSignOut,
                enabled = !busy,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                Text("Sign out", color = CourtGreen)
            }
        }
    }
}

@Composable
private fun CenterLoading() {
    Box(
        Modifier
            .fillMaxSize()
            .systemBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(color = CourtGreen)
    }
}

@Composable
fun MainApp(
    user: CourtUser,
    db: FirebaseFirestore,
    onLogout: () -> Unit,
    onAccountDeleted: () -> Unit
) {
    var venues by remember { mutableStateOf<List<Venue>>(emptyList()) }
    var venuesLoading by remember { mutableStateOf(true) }
    var venuesError by remember { mutableStateOf("") }
    var selectedTab by remember { mutableStateOf(AppTab.EXPLORE) }
    var search by remember { mutableStateOf("") }
    var sport by remember { mutableStateOf("All") }
    var bookingVenue by remember { mutableStateOf<Venue?>(null) }
    var infoMessage by remember { mutableStateOf("") }

    DisposableEffect(Unit) {
        val listener: ListenerRegistration = db.collection("venues")
            .whereEqualTo("active", true)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    venuesError = error.localizedMessage ?: "Could not load venues."
                    venuesLoading = false
                } else {
                    venuesError = ""
                    venues = snapshot?.documents?.map { d -> d.toVenue() } ?: emptyList()
                    venuesLoading = false
                }
            }
        onDispose { listener.remove() }
    }

    val tabs = remember(user.role) {
        if (user.role == "OWNER") {
            listOf(AppTab.EXPLORE, AppTab.BOOKINGS, AppTab.OWNER, AppTab.PROFILE)
        } else {
            listOf(AppTab.EXPLORE, AppTab.BOOKINGS, AppTab.PROFILE)
        }
    }

    LaunchedEffect(tabs) {
        if (selectedTab !in tabs) {
            selectedTab = AppTab.EXPLORE
        }
    }

    Scaffold(
        bottomBar = {
            NavigationBar(containerColor = Color.White) {
                tabs.forEach { tab ->
                    NavigationBarItem(
                        selected = selectedTab == tab,
                        onClick = {
                            selectedTab = tab
                            bookingVenue = null
                        },
                        icon = {
                            Icon(
                                painter = painterResource(tab.iconRes),
                                contentDescription = tab.label
                            )
                        },
                        label = { Text(tab.label) }
                    )
                }
            }
        },
        containerColor = CourtPage
    ) { padding ->
        if (bookingVenue != null) {
            BookingScreen(
                venue = bookingVenue!!,
                user = user,
                db = db,
                modifier = Modifier.padding(padding),
                onBack = { bookingVenue = null },
                onDone = {
                    bookingVenue = null
                    selectedTab = AppTab.BOOKINGS
                    infoMessage = "Booking confirmed! Show your QR pass at the venue."
                }
            )
        } else {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(CourtGreen)
                        .padding(horizontal = 20.dp, vertical = 18.dp)
                ) {
                    Text(
                        "COURTBOOK",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        when (selectedTab) {
                            AppTab.EXPLORE -> "Find your game."
                            AppTab.BOOKINGS -> "Your bookings"
                            AppTab.OWNER -> "Venue dashboard"
                            AppTab.PROFILE -> "Your profile"
                        },
                        color = Color.White,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        stringResource(R.string.app_motto),
                        color = Color(0xFFD9F0E2),
                        fontSize = 14.sp
                    )
                    if (selectedTab == AppTab.EXPLORE) {
                        Spacer(Modifier.height(14.dp))
                        OutlinedTextField(
                            value = search,
                            onValueChange = { search = it },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("Search venue, sport or city...") },
                            singleLine = true,
                            trailingIcon = {
                                if (search.isNotEmpty()) {
                                    TextButton(onClick = { search = "" }) {
                                        Text("Clear", color = CourtGreen)
                                    }
                                }
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = Color.White,
                                unfocusedContainerColor = Color.White,
                                focusedTextColor = Color.Black,
                                unfocusedTextColor = Color.Black
                            )
                        )
                    }
                }

                when (selectedTab) {
                    AppTab.EXPLORE -> {
                        Column(Modifier.padding(horizontal = 16.dp)) {
                            Spacer(Modifier.height(12.dp))
                            Text(
                                "Choose your sport",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = CourtInk
                            )
                            Spacer(Modifier.height(6.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(AVAILABLE_SPORTS) { sportOption ->
                                    FilterChip(
                                        selected = sport == sportOption,
                                        onClick = { sport = sportOption },
                                        label = { Text(sportOption) }
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "Available venues",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = CourtInk
                            )
                        }
                        when {
                            venuesLoading -> CenterLoading()
                            venuesError.isNotBlank() -> {
                                Text(
                                    venuesError,
                                    Modifier.padding(16.dp),
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                            else -> {
                                val filtered = venues.filter {
                                    (sport == "All" || it.sport == sport) &&
                                        "${it.name} ${it.sport} ${it.location}".contains(search.trim(), ignoreCase = true)
                                }
                                LazyColumn(
                                    contentPadding = PaddingValues(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    items(filtered, key = { it.id }) { venue ->
                                        VenueCard(venue) { bookingVenue = it }
                                    }
                                    if (filtered.isEmpty()) {
                                        item {
                                            Text(
                                                if (venues.isEmpty()) {
                                                    "No venues listed yet. Venue owners can add courts from the Owner tab."
                                                } else {
                                                    "No venues match your search or selected sport."
                                                },
                                                color = Color.Gray
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    AppTab.BOOKINGS -> BookingList(user, db) { infoMessage = it }
                    AppTab.OWNER -> OwnerDashboard(user, db) { infoMessage = it }
                    AppTab.PROFILE -> ProfileScreen(user, db, onLogout, onAccountDeleted)
                }
            }
        }
    }

    if (infoMessage.isNotBlank()) {
        AlertDialog(
            onDismissRequest = { infoMessage = "" },
            confirmButton = {
                TextButton(onClick = { infoMessage = "" }) { Text("OK") }
            },
            text = { Text(infoMessage) }
        )
    }
}

@Composable
fun VenueCard(venue: Venue, onBookClick: (Venue) -> Unit) {
    var details by remember { mutableStateOf(false) }

    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(2.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(56.dp)
                        .background(CourtLightGreen, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_court_venue),
                        contentDescription = null,
                        tint = CourtGreen,
                        modifier = Modifier.size(30.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(venue.name, fontWeight = FontWeight.Bold, color = CourtInk, fontSize = 16.sp)
                    Text("${venue.sport} • ${venue.location}", fontSize = 13.sp, color = Color.Gray)
                    Text("Rating: ${venue.rating}", color = CourtGold, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Starting from", fontSize = 12.sp, color = Color.Gray)
                    Text(
                        "₹${venue.price} / hour",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = CourtGreen
                    )
                }
                Button(
                    onClick = { details = true },
                    colors = ButtonDefaults.buttonColors(containerColor = CourtGreen)
                ) {
                    Text("View venue")
                }
            }
        }
    }

    if (details) {
        AlertDialog(
            onDismissRequest = { details = false },
            title = { Text(venue.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${venue.sport} • ${venue.location}", fontWeight = FontWeight.SemiBold)
                    if (venue.description.isNotBlank()) {
                        Text(venue.description, color = Color.DarkGray)
                    }
                    Text("₹${venue.price} per hour (Pay at venue)", color = CourtGreen, fontWeight = FontWeight.Bold)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        details = false
                        onBookClick(venue)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CourtGreen)
                ) {
                    Text("Book this venue")
                }
            },
            dismissButton = {
                TextButton(onClick = { details = false }) { Text("Close") }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BookingScreen(
    venue: Venue,
    user: CourtUser,
    db: FirebaseFirestore,
    modifier: Modifier = Modifier,
    onBack: () -> Unit,
    onDone: () -> Unit
) {
    BackHandler { onBack() }

    val dateOptions = remember { BookingUtils.upcomingDates(days = 7) }
    var date by remember { mutableStateOf(dateOptions.first().second) }
    var bookedSlots by remember { mutableStateOf<Set<String>>(emptySet()) }
    var slotsLoading by remember { mutableStateOf(true) }
    var selectedTime by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var showConfirm by remember { mutableStateOf(false) }

    DisposableEffect(venue.id, date) {
        slotsLoading = true
        val reg = db.collection("slotReservations")
            .whereEqualTo("venueId", venue.id)
            .whereEqualTo("date", date)
            .addSnapshotListener { snapshot, e ->
                if (e != null) {
                    error = e.localizedMessage ?: "Could not load slot availability."
                    slotsLoading = false
                } else {
                    bookedSlots = snapshot?.documents
                        ?.mapNotNull { it.getString("time") }
                        ?.toSet()
                        ?: emptySet()
                    slotsLoading = false
                }
            }
        onDispose { reg.remove() }
    }

    LaunchedEffect(date, bookedSlots) {
        val currentSelection = selectedTime
        if (currentSelection == null ||
            currentSelection in bookedSlots ||
            BookingUtils.isSlotInPast(date, currentSelection)
        ) {
            selectedTime = DEFAULT_TIME_SLOTS.firstOrNull { slot ->
                slot !in bookedSlots && !BookingUtils.isSlotInPast(date, slot)
            }
        }
    }

    Column(
        modifier
            .fillMaxSize()
            .background(CourtPage)
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
    ) {
        TextButton(onClick = onBack, contentPadding = PaddingValues(0.dp)) {
            Text("← Back to venues", color = CourtGreen)
        }
        Spacer(Modifier.height(4.dp))
        Text("Book your court", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = CourtInk)
        Spacer(Modifier.height(6.dp))
        Text(venue.name, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = CourtInk)
        Text("${venue.sport} • ${venue.location}", color = Color.Gray)

        Spacer(Modifier.height(20.dp))
        Text("Choose date", fontWeight = FontWeight.Bold, color = CourtInk)
        Spacer(Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(dateOptions) { (label, value) ->
                FilterChip(
                    selected = date == value,
                    onClick = {
                        date = value
                        error = ""
                    },
                    label = { Text(label) }
                )
            }
        }

        Spacer(Modifier.height(20.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Choose time", fontWeight = FontWeight.Bold, color = CourtInk)
            if (slotsLoading) {
                Text("Checking availability...", fontSize = 12.sp, color = Color.Gray)
            }
        }
        Spacer(Modifier.height(8.dp))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DEFAULT_TIME_SLOTS.forEach { slot ->
                val isBooked = slot in bookedSlots
                val isPast = BookingUtils.isSlotInPast(date, slot)
                val available = !isBooked && !isPast
                val chipLabel = when {
                    isBooked -> "$slot (Booked)"
                    isPast -> "$slot (Passed)"
                    else -> slot
                }
                FilterChip(
                    selected = selectedTime == slot && available,
                    onClick = { if (available) selectedTime = slot },
                    enabled = available,
                    label = { Text(chipLabel) }
                )
            }
        }

        Spacer(Modifier.height(24.dp))
        Card(
            colors = CardDefaults.cardColors(containerColor = Color.White),
            shape = RoundedCornerShape(14.dp)
        ) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text("Total payable at venue", fontSize = 13.sp, color = Color.Gray)
                Text(
                    "₹${venue.price}",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = CourtGreen
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Pay directly at the court before your match begins.",
                    fontSize = 12.sp,
                    color = Color.Gray
                )
            }
        }

        if (error.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(error, color = MaterialTheme.colorScheme.error)
        }

        Spacer(Modifier.height(16.dp))
        Button(
            onClick = {
                error = ""
                showConfirm = true
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = CourtGreen),
            enabled = !busy && !slotsLoading && selectedTime != null
        ) {
            Text(if (selectedTime == null) "No slots available" else "Reserve court")
        }
    }

    if (showConfirm && selectedTime != null) {
        val chosenTime = selectedTime!!
        AlertDialog(
            onDismissRequest = { if (!busy) showConfirm = false },
            title = { Text("Confirm booking") },
            text = {
                Text(
                    "Venue: ${venue.name}\nDate: $date\nTime: $chosenTime\nAmount: ₹${venue.price} (Pay at venue)"
                )
            },
            confirmButton = {
                Button(
                    enabled = !busy,
                    onClick = {
                        if (BookingUtils.isSlotInPast(date, chosenTime)) {
                            showConfirm = false
                            error = "That time slot has already passed. Please choose another."
                            return@Button
                        }
                        busy = true
                        error = ""
                        val bookingRef = db.collection("bookings").document()
                        val slotKey = BookingUtils.buildSlotKey(venue.id, date, chosenTime)
                        val slotRef = db.collection("slotReservations").document(slotKey)
                        val now = System.currentTimeMillis()
                        val bookingData = hashMapOf<String, Any>(
                            "bookingId" to bookingRef.id,
                            "slotKey" to slotKey,
                            "venueId" to venue.id,
                            "venueName" to venue.name,
                            "ownerId" to venue.ownerId,
                            "sport" to venue.sport,
                            "location" to venue.location,
                            "userId" to user.uid,
                            "userEmail" to user.email,
                            "date" to date,
                            "time" to chosenTime,
                            "price" to venue.price,
                            "status" to "CONFIRMED",
                            "paymentStatus" to "PAY_AT_VENUE",
                            "createdAt" to now
                        )
                        db.runTransaction { transaction ->
                            val existing = transaction.get(slotRef)
                            if (existing.exists()) {
                                throw IllegalStateException("This time slot has already been booked. Please choose another.")
                            }
                            transaction.set(
                                slotRef,
                                mapOf(
                                    "slotKey" to slotKey,
                                    "bookingId" to bookingRef.id,
                                    "venueId" to venue.id,
                                    "ownerId" to venue.ownerId,
                                    "userId" to user.uid,
                                    "date" to date,
                                    "time" to chosenTime
                                )
                            )
                            transaction.set(bookingRef, bookingData)
                            null
                        }.addOnSuccessListener {
                            busy = false
                            showConfirm = false
                            onDone()
                        }.addOnFailureListener { e ->
                            busy = false
                            error = e.localizedMessage ?: "Booking failed. Please try another slot."
                            showConfirm = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CourtGreen)
                ) {
                    if (busy) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = Color.White)
                    } else {
                        Text("Confirm booking")
                    }
                }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { showConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
fun BookingList(
    user: CourtUser,
    db: FirebaseFirestore,
    onMessage: (String) -> Unit
) {
    var bookings by remember { mutableStateOf<List<CourtBooking>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var cancellingBooking by remember { mutableStateOf<CourtBooking?>(null) }
    var cancelBusy by remember { mutableStateOf(false) }

    DisposableEffect(user.uid) {
        val registration = db.collection("bookings")
            .whereEqualTo("userId", user.uid)
            .addSnapshotListener { snapshot, e ->
                if (e != null) {
                    error = e.localizedMessage ?: "Could not load bookings."
                    loading = false
                } else {
                    error = ""
                    bookings = snapshot?.documents
                        ?.map { d -> d.toCourtBooking() }
                        ?.sortedWith(
                            compareByDescending<CourtBooking> { it.createdAt }
                                .thenByDescending { it.date }
                        )
                        ?: emptyList()
                    loading = false
                }
            }
        onDispose { registration.remove() }
    }

    when {
        loading -> CenterLoading()
        error.isNotBlank() -> {
            Text(error, Modifier.padding(20.dp), color = MaterialTheme.colorScheme.error)
        }
        bookings.isEmpty() -> {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "No bookings yet. Explore courts and reserve your first slot!",
                    color = Color.Gray
                )
            }
        }
        else -> {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(bookings, key = { it.id }) { booking ->
                    val statusColor = when (booking.status) {
                        "CONFIRMED" -> CourtGreen
                        "CHECKED_IN" -> CourtGold
                        "CANCELLED" -> CourtError
                        else -> Color.Gray
                    }
                    Card(
                        Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        shape = RoundedCornerShape(16.dp),
                        elevation = CardDefaults.cardElevation(2.dp)
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    booking.venueName,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 17.sp,
                                    color = CourtInk,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    booking.status,
                                    color = statusColor,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text("${booking.date} • ${booking.time}", color = Color.DarkGray)
                            Text("₹${booking.price} • ${formatPaymentLabel(booking.paymentStatus)}", color = CourtGreen)
                            Text("Booking ID: ${booking.id}", fontSize = 11.sp, color = Color.Gray)

                            if (booking.status != "CANCELLED") {
                                Spacer(Modifier.height(10.dp))
                                QrCode(booking.id)
                            }

                            if (booking.status == "CONFIRMED") {
                                Spacer(Modifier.height(8.dp))
                                TextButton(
                                    onClick = { cancellingBooking = booking },
                                    contentPadding = PaddingValues(0.dp)
                                ) {
                                    Text("Cancel booking", color = CourtError)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (cancellingBooking != null) {
        val target = cancellingBooking!!
        AlertDialog(
            onDismissRequest = { if (!cancelBusy) cancellingBooking = null },
            title = { Text("Cancel booking?") },
            text = {
                Text("Cancel ${target.venueName} on ${target.date} at ${target.time}? This slot will be released for others.")
            },
            confirmButton = {
                Button(
                    enabled = !cancelBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = CourtError),
                    onClick = {
                        cancelBusy = true
                        val bookingRef = db.collection("bookings").document(target.id)
                        val slotKey = target.slotKey.ifBlank {
                            BookingUtils.buildSlotKey(target.venueId, target.date, target.time)
                        }
                        val slotRef = db.collection("slotReservations").document(slotKey)
                        db.runTransaction { tx ->
                            tx.update(bookingRef, "status", "CANCELLED")
                            tx.delete(slotRef)
                            null
                        }.addOnSuccessListener {
                            cancelBusy = false
                            cancellingBooking = null
                            onMessage("Booking cancelled.")
                        }.addOnFailureListener { e ->
                            cancelBusy = false
                            cancellingBooking = null
                            onMessage(e.localizedMessage ?: "Could not cancel booking.")
                        }
                    }
                ) {
                    if (cancelBusy) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = Color.White)
                    } else {
                        Text("Yes, cancel")
                    }
                }
            },
            dismissButton = {
                TextButton(enabled = !cancelBusy, onClick = { cancellingBooking = null }) {
                    Text("Keep")
                }
            }
        )
    }
}

@Composable
fun QrCode(qrText: String) {
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = qrText) {
        value = withContext(Dispatchers.Default) {
            try {
                val size = 280
                val matrix = QRCodeWriter().encode(qrText, BarcodeFormat.QR_CODE, size, size)
                val pixels = IntArray(size * size)
                for (y in 0 until size) {
                    val rowOffset = y * size
                    for (x in 0 until size) {
                        pixels[rowOffset + x] = if (matrix[x, y]) AndroidColor.BLACK else AndroidColor.WHITE
                    }
                }
                Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
            } catch (_: Exception) {
                null
            }
        }
    }

    if (bitmap != null) {
        Image(
            bitmap = bitmap!!.asImageBitmap(),
            contentDescription = "Booking QR code",
            modifier = Modifier
                .size(140.dp)
                .background(Color.White)
        )
    }
}

@Composable
fun OwnerDashboard(
    user: CourtUser,
    db: FirebaseFirestore,
    onMessage: (String) -> Unit
) {
    var ownVenues by remember { mutableStateOf<List<Venue>>(emptyList()) }
    var venuesError by remember { mutableStateOf("") }
    var ownerBookings by remember { mutableStateOf<List<CourtBooking>>(emptyList()) }
    var bookingsError by remember { mutableStateOf("") }

    var showVenueDialog by remember { mutableStateOf(false) }
    var editingVenue by remember { mutableStateOf<Venue?>(null) }
    var name by remember { mutableStateOf("") }
    var sport by remember { mutableStateOf("Box Cricket") }
    var location by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var dialogError by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    var venueToToggle by remember { mutableStateOf<Venue?>(null) }
    var showCheckInDialog by remember { mutableStateOf(false) }
    var checkInBookingId by remember { mutableStateOf("") }
    var checkInMessage by remember { mutableStateOf("") }
    var checkInBusy by remember { mutableStateOf(false) }

    DisposableEffect(user.uid) {
        val reg = db.collection("venues")
            .whereEqualTo("ownerId", user.uid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    venuesError = error.localizedMessage ?: "Could not load your venues."
                } else {
                    venuesError = ""
                    ownVenues = snapshot?.documents?.map { it.toVenue() } ?: emptyList()
                }
            }
        onDispose { reg.remove() }
    }

    DisposableEffect(user.uid, ownVenues.map { it.id }) {
        val ids = ownVenues.map { it.id }
        if (ids.isEmpty()) {
            ownerBookings = emptyList()
            bookingsError = ""
            onDispose { }
        } else {
            // Firestore whereIn supports up to 30 values per query.
            val registration = db.collection("bookings")
                .whereIn("venueId", ids.take(30))
                .addSnapshotListener { snap, error ->
                    if (error != null) {
                        bookingsError = error.localizedMessage ?: "Could not load venue bookings."
                    } else {
                        bookingsError = ""
                        ownerBookings = snap?.documents
                            ?.map { it.toCourtBooking() }
                            ?.sortedWith(
                                compareByDescending<CourtBooking> { it.createdAt }
                                    .thenByDescending { it.date }
                            )
                            ?: emptyList()
                    }
                }
            onDispose { registration.remove() }
        }
    }

    val activeBookings = ownerBookings.filter { it.status == "CONFIRMED" || it.status == "CHECKED_IN" }
    val revenue = activeBookings.sumOf { it.price }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Owner overview", fontWeight = FontWeight.Bold, fontSize = 21.sp, color = CourtInk)
                    Text("${ownVenues.size} venue(s) listed", color = Color.Gray)
                }
                Button(
                    onClick = {
                        editingVenue = null
                        name = ""
                        sport = "Box Cricket"
                        location = ""
                        price = ""
                        description = ""
                        dialogError = ""
                        showVenueDialog = true
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CourtGreen)
                ) {
                    Text("Add venue")
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SummaryCard("Active bookings", activeBookings.size.toString(), Modifier.weight(1f))
                SummaryCard("Booking value", "₹$revenue", Modifier.weight(1f))
            }
        }

        item {
            OutlinedButton(
                onClick = {
                    checkInBookingId = ""
                    checkInMessage = ""
                    showCheckInDialog = true
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Verify / Check in player booking", color = CourtGreen)
            }
        }

        if (venuesError.isNotBlank()) {
            item { Text(venuesError, color = MaterialTheme.colorScheme.error) }
        }

        item {
            Text("Your venues", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = CourtInk)
            if (ownVenues.isEmpty()) {
                Text("You haven't added a venue yet.", color = Color.Gray, modifier = Modifier.padding(top = 6.dp))
            }
        }

        items(ownVenues, key = { it.id }) { venue ->
            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(Modifier.padding(14.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(venue.name, fontWeight = FontWeight.Bold, color = CourtInk)
                        Text(
                            if (venue.active) "ACTIVE" else "HIDDEN",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (venue.active) CourtGreen else Color.Gray
                        )
                    }
                    Text("${venue.sport} • ${venue.location}", color = Color.DarkGray)
                    Text("₹${venue.price}/hour", color = CourtGreen, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            editingVenue = venue
                            name = venue.name
                            sport = venue.sport.ifBlank { "Box Cricket" }
                            location = venue.location
                            price = venue.price.toString()
                            description = venue.description
                            dialogError = ""
                            showVenueDialog = true
                        }) {
                            Text("Edit", color = CourtGreen)
                        }
                        TextButton(onClick = { venueToToggle = venue }) {
                            Text(
                                if (venue.active) "Deactivate" else "Reactivate",
                                color = if (venue.active) CourtError else CourtGreen
                            )
                        }
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(4.dp))
            Text("Recent bookings", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = CourtInk)
            if (bookingsError.isNotBlank()) {
                Text(bookingsError, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 6.dp))
            } else if (ownerBookings.isEmpty()) {
                Text("No bookings for your venues yet.", color = Color.Gray, modifier = Modifier.padding(top = 6.dp))
            }
        }

        items(ownerBookings.take(30), key = { it.id }) { booking ->
            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(Modifier.padding(12.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(booking.venueName, fontWeight = FontWeight.Bold, color = CourtInk)
                        Text(
                            booking.status,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = when (booking.status) {
                                "CONFIRMED" -> CourtGreen
                                "CHECKED_IN" -> CourtGold
                                else -> CourtError
                            }
                        )
                    }
                    Text("${booking.date} • ${booking.time}")
                    Text("₹${booking.price} • ${formatPaymentLabel(booking.paymentStatus)}", color = CourtGreen)
                    Text("Booking ID: ${booking.id}", color = Color.Gray, fontSize = 10.sp)
                }
            }
        }
    }

    if (showVenueDialog) {
        AlertDialog(
            onDismissRequest = { if (!busy) showVenueDialog = false },
            title = { Text(if (editingVenue == null) "Add a venue" else "Edit venue") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(name, { name = it }, label = { Text("Venue name") }, singleLine = true)
                    OutlinedTextField(location, { location = it }, label = { Text("City / location") }, singleLine = true)
                    OutlinedTextField(
                        price,
                        { price = it },
                        label = { Text("Price per hour (₹)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                    OutlinedTextField(description, { description = it }, label = { Text("Description") })
                    Text("Sport", fontWeight = FontWeight.SemiBold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(VENUE_SPORTS) { sportOption ->
                            FilterChip(
                                selected = sport == sportOption,
                                onClick = { sport = sportOption },
                                label = { Text(sportOption) }
                            )
                        }
                    }
                    if (dialogError.isNotBlank()) {
                        Text(dialogError, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !busy,
                    onClick = {
                        val validationError = BookingUtils.validateVenueInput(name, location, price)
                        if (validationError != null) {
                            dialogError = validationError
                            return@Button
                        }
                        dialogError = ""
                        busy = true
                        val amount = price.trim().toLong()
                        val target = editingVenue
                        if (target == null) {
                            val data = mapOf(
                                "name" to name.trim(),
                                "sport" to sport,
                                "location" to location.trim(),
                                "price" to amount,
                                "rating" to "New",
                                "ownerId" to user.uid,
                                "description" to description.trim(),
                                "active" to true,
                                "createdAt" to System.currentTimeMillis()
                            )
                            db.collection("venues").add(data)
                                .addOnSuccessListener {
                                    busy = false
                                    showVenueDialog = false
                                    onMessage("Venue added successfully.")
                                }
                                .addOnFailureListener {
                                    busy = false
                                    dialogError = it.localizedMessage ?: "Could not add venue."
                                }
                        } else {
                            val updates = mapOf(
                                "name" to name.trim(),
                                "sport" to sport,
                                "location" to location.trim(),
                                "price" to amount,
                                "description" to description.trim()
                            )
                            db.collection("venues").document(target.id).update(updates)
                                .addOnSuccessListener {
                                    busy = false
                                    showVenueDialog = false
                                    onMessage("Venue updated.")
                                }
                                .addOnFailureListener {
                                    busy = false
                                    dialogError = it.localizedMessage ?: "Could not update venue."
                                }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CourtGreen)
                ) {
                    Text(if (busy) "Saving..." else "Save venue")
                }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { showVenueDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (venueToToggle != null) {
        val target = venueToToggle!!
        val nextActive = !target.active
        AlertDialog(
            onDismissRequest = { venueToToggle = null },
            title = { Text(if (nextActive) "Reactivate venue?" else "Deactivate venue?") },
            text = {
                Text(
                    if (nextActive) {
                        "Show ${target.name} in Explore again?"
                    } else {
                        "Hide ${target.name} from Explore? You can reactivate it later from your dashboard."
                    }
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (nextActive) CourtGreen else CourtError
                    ),
                    onClick = {
                        venueToToggle = null
                        db.collection("venues").document(target.id).update("active", nextActive)
                            .addOnSuccessListener {
                                onMessage(
                                    if (nextActive) "Venue is now visible in Explore."
                                    else "Venue hidden from Explore."
                                )
                            }
                            .addOnFailureListener {
                                onMessage(it.localizedMessage ?: "Could not update venue.")
                            }
                    }
                ) {
                    Text(if (nextActive) "Reactivate" else "Deactivate")
                }
            },
            dismissButton = {
                TextButton(onClick = { venueToToggle = null }) { Text("Cancel") }
            }
        )
    }

    if (showCheckInDialog) {
        AlertDialog(
            onDismissRequest = { if (!checkInBusy) showCheckInDialog = false },
            title = { Text("Check in player") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Enter the Booking ID from the player's QR pass:")
                    OutlinedTextField(
                        value = checkInBookingId,
                        onValueChange = { checkInBookingId = it },
                        label = { Text("Booking ID") },
                        singleLine = true
                    )
                    if (checkInMessage.isNotBlank()) {
                        Text(checkInMessage, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !checkInBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = CourtGreen),
                    onClick = {
                        val trimmedId = checkInBookingId.trim()
                        val match = ownerBookings.firstOrNull { it.id == trimmedId }
                        when {
                            trimmedId.isBlank() -> checkInMessage = "Enter a Booking ID."
                            match == null -> checkInMessage = "No booking with that ID was found for your venues."
                            match.status == "CANCELLED" -> checkInMessage = "This booking was cancelled."
                            match.status == "CHECKED_IN" -> checkInMessage = "Player is already checked in."
                            else -> {
                                checkInBusy = true
                                db.collection("bookings").document(match.id)
                                    .update("status", "CHECKED_IN")
                                    .addOnSuccessListener {
                                        checkInBusy = false
                                        showCheckInDialog = false
                                        onMessage("Checked in ${match.venueName} (${match.date} • ${match.time}).")
                                    }
                                    .addOnFailureListener { e ->
                                        checkInBusy = false
                                        checkInMessage = e.localizedMessage ?: "Check-in failed."
                                    }
                            }
                        }
                    }
                ) {
                    Text(if (checkInBusy) "Checking..." else "Check in")
                }
            },
            dismissButton = {
                TextButton(enabled = !checkInBusy, onClick = { showCheckInDialog = false }) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
private fun SummaryCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = CourtLightGreen)) {
        Column(Modifier.padding(14.dp)) {
            Text(label, color = Color.Gray, fontSize = 12.sp)
            Text(value, fontWeight = FontWeight.Bold, color = CourtGreen, fontSize = 20.sp)
        }
    }
}

@Composable
fun ProfileScreen(
    user: CourtUser,
    db: FirebaseFirestore,
    onLogout: () -> Unit,
    onAccountDeleted: () -> Unit
) {
    val auth = remember { FirebaseAuth.getInstance() }
    var showLogoutDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var deletePassword by remember { mutableStateOf("") }
    var deleteError by remember { mutableStateOf("") }
    var deleteBusy by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(user.name, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = CourtInk)
        Text(user.email, color = Color.Gray)
        Spacer(Modifier.height(8.dp))
        Text("Account type: ${user.role}", color = CourtGreen, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text("Version ${BuildConfig.VERSION_NAME}", fontSize = 12.sp, color = Color.Gray)

        Spacer(Modifier.height(28.dp))
        Button(
            onClick = { showLogoutDialog = true },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = CourtGreen)
        ) {
            Text("Logout")
        }

        Spacer(Modifier.height(12.dp))
        OutlinedButton(
            onClick = {
                deletePassword = ""
                deleteError = ""
                showDeleteDialog = true
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Delete account", color = CourtError)
        }
    }

    if (showLogoutDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutDialog = false },
            title = { Text("Log out?") },
            text = { Text("You can sign back in anytime with your verified email.") },
            confirmButton = {
                Button(
                    onClick = {
                        showLogoutDialog = false
                        onLogout()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CourtGreen)
                ) {
                    Text("Logout")
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { if (!deleteBusy) showDeleteDialog = false },
            title = { Text("Delete account permanently?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("This permanently deletes your CourtBook profile and login. Enter your password to confirm:")
                    OutlinedTextField(
                        value = deletePassword,
                        onValueChange = { deletePassword = it },
                        label = { Text("Password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation()
                    )
                    if (deleteError.isNotBlank()) {
                        Text(deleteError, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !deleteBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = CourtError),
                    onClick = {
                        val current = auth.currentUser
                        if (current == null || deletePassword.isBlank()) {
                            deleteError = "Enter your password to confirm deletion."
                            return@Button
                        }
                        deleteBusy = true
                        deleteError = ""
                        val credential = EmailAuthProvider.getCredential(user.email, deletePassword)
                        current.reauthenticate(credential)
                            .addOnSuccessListener {
                                db.collection("users").document(user.uid).delete()
                                    .addOnCompleteListener {
                                        current.delete()
                                            .addOnSuccessListener {
                                                deleteBusy = false
                                                showDeleteDialog = false
                                                onAccountDeleted()
                                            }
                                            .addOnFailureListener { e ->
                                                deleteBusy = false
                                                deleteError = e.localizedMessage ?: "Could not delete login."
                                            }
                                    }
                            }
                            .addOnFailureListener { e ->
                                deleteBusy = false
                                deleteError = e.localizedMessage ?: "Incorrect password."
                            }
                    }
                ) {
                    if (deleteBusy) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = Color.White)
                    } else {
                        Text("Delete permanently")
                    }
                }
            },
            dismissButton = {
                TextButton(enabled = !deleteBusy, onClick = { showDeleteDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

private fun com.google.firebase.firestore.DocumentSnapshot.toVenue(): Venue = Venue(
    id = id,
    name = getString("name") ?: "",
    sport = getString("sport") ?: "",
    location = getString("location") ?: "",
    price = getLong("price") ?: 0L,
    rating = getString("rating") ?: "New",
    ownerId = getString("ownerId") ?: "",
    description = getString("description") ?: "",
    active = getBoolean("active") ?: true
)

private fun com.google.firebase.firestore.DocumentSnapshot.toCourtBooking(): CourtBooking = CourtBooking(
    id = id,
    venueId = getString("venueId") ?: "",
    venueName = getString("venueName") ?: "Venue",
    ownerId = getString("ownerId") ?: "",
    userId = getString("userId") ?: "",
    date = getString("date") ?: "",
    time = getString("time") ?: "",
    price = getLong("price") ?: 0L,
    status = getString("status") ?: "CONFIRMED",
    paymentStatus = getString("paymentStatus") ?: "PAY_AT_VENUE",
    slotKey = getString("slotKey") ?: "",
    createdAt = getLong("createdAt") ?: 0L
)

private fun formatPaymentLabel(paymentStatus: String): String = when (paymentStatus) {
    "PAY_AT_VENUE" -> "Pay at venue"
    "DEMO_PAID" -> "Pay at venue"
    else -> paymentStatus
}
