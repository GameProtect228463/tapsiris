
package com.TJPK.tapsiris.presentation.notifications

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.TJPK.tapsiris.notifications.NotificationHistoryManager
import com.TJPK.tapsiris.notifications.NotificationHistoryItem
import com.TJPK.tapsiris.notifications.NotificationHelper
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsScreen(
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    var notifications by remember {
        mutableStateOf(NotificationHistoryManager.getAll(context))
    }

    val unreadCount = notifications.count { !it.isRead }

    Scaffold(
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState)
        },
        topBar = {
            TopAppBar(
                title = {
                    Text("Уведомления")
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.Default.ArrowBack,
                            contentDescription = "Назад"
                        )
                    }
                },
                actions = {
                    if (notifications.isNotEmpty()) {
                        TextButton(
                            onClick = {
                                NotificationHistoryManager.clear(context)
                                notifications = emptyList()
                            }
                        ) {
                            Text("Очистить")
                        }
                    }
                }
            )
        }
    ) { paddingValues ->

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {

            // Кнопка тестового уведомления
            Button(
                onClick = {
                    val success = NotificationHelper.sendTestNotification(context)

                    notifications = NotificationHistoryManager.getAll(context)

                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(
                            if (success) {
                                "Тестовое уведомление отправлено"
                            } else {
                                "Не удалось отправить. Проверь разрешение на уведомления."
                            }
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text("Отправить тестовое уведомление")
            }

            // Счётчик непрочитанных
            if (notifications.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Непрочитано: $unreadCount",
                        style = MaterialTheme.typography.titleSmall
                    )

                    if (unreadCount > 0) {
                        TextButton(
                            onClick = {
                                NotificationHistoryManager.markAllAsRead(context)
                                notifications = NotificationHistoryManager.getAll(context)
                            }
                        ) {
                            Text("Прочитать все")
                        }
                    }
                }
            }

            // Список уведомлений
            if (notifications.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "История уведомлений пуста",
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(
                        items = notifications,
                        key = { it.timestamp }
                    ) { notification ->

                        NotificationCard(
                            notification = notification,
                            onMarkRead = {
                                NotificationHistoryManager.markAsRead(
                                    context,
                                    notification.timestamp
                                )

                                notifications =
                                    NotificationHistoryManager.getAll(context)
                            },
                            onDelete = {
                                NotificationHistoryManager.delete(
                                    context,
                                    notification.timestamp
                                )

                                notifications =
                                    NotificationHistoryManager.getAll(context)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationCard(
    notification: NotificationHistoryItem,
    onMarkRead: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (!notification.isRead) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surface
            }
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = notification.type,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )

                Text(
                    text = if (!notification.isRead) "Новое" else "Прочитано",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = notification.title,
                style = MaterialTheme.typography.titleMedium
            )

            Text(
                text = notification.body,
                style = MaterialTheme.typography.bodyMedium
            )

            Text(
                text = DateFormat.getDateTimeInstance(
                    DateFormat.SHORT,
                    DateFormat.SHORT
                ).format(Date(notification.timestamp)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (!notification.isRead) {
                    TextButton(onClick = onMarkRead) {
                        Text("Прочитано")
                    }
                } else {
                    Spacer(modifier = Modifier.width(1.dp))
                }

                TextButton(onClick = onDelete) {
                    Text(
                        text = "Удалить",
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}
