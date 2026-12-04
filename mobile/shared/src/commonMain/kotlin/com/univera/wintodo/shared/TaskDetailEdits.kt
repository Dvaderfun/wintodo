@file:OptIn(kotlin.experimental.ExperimentalObjCRefinement::class)

package com.univera.wintodo.shared

import kotlin.native.HiddenFromObjC

// The Android detail screen edits one field at a time. SwiftUI keeps its existing atomic form save.
@HiddenFromObjC
suspend fun TaskRepository.setTitle(id: String, title: String): TaskBoard = editDetails(id, title = title)

@HiddenFromObjC
suspend fun TaskRepository.setNotes(id: String, notes: String): TaskBoard = editDetails(id, notes = notes)

@HiddenFromObjC
suspend fun TaskRepository.setDueDate(id: String, dueDate: String?): TaskBoard = editDetails(id) { dueDate }

@HiddenFromObjC
suspend fun TaskRepository.setInMyDay(id: String, included: Boolean): TaskBoard =
    editDetails(id, dayChange = if (included) DayChange.ADD else DayChange.REMOVE)

@HiddenFromObjC
suspend fun TaskRepository.addStep(parentId: String, title: String, stepId: String): TaskBoard =
    insertStep(parentId, title, stepId)
