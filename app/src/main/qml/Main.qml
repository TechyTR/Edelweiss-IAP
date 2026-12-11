import QtQuick
import QtQuick.Controls
import QtQuick.Layouts

ApplicationWindow {
    id: root
    width: 412
    height: 915
    visible: true
    title: "Iris Privacy — RGB Prototip"

    readonly property color bgComfort: "#141619"
    readonly property color surfaceComfort: "#1C2026"
    readonly property color surfaceElevated: "#252A33"
    readonly property color borderSubtle: "#323946"
    readonly property color textPrimary: "#E3E6EC"
    readonly property color textSecondary: "#A4ADBA"
    readonly property color accentSage: "#8FB3A9"
    readonly property color accentSlate: "#9BB4D8"
    readonly property color alertSoftRed: "#D47A7A"

    readonly property bool cameraGranted: iapController ? iapController.cameraGranted : false
    readonly property bool enrolled: iapController ? iapController.enrolled : false
    readonly property string envMode: iapController ? iapController.environmentMode : "HOME"
    readonly property string powerState: iapController ? iapController.powerState : "IDLE"
    readonly property string overallDecision: iapController ? iapController.overallDecision : "UNKNOWN"
    readonly property string leftDecision: iapController ? iapController.leftDecision : "UNKNOWN"
    readonly property string rightDecision: iapController ? iapController.rightDecision : "UNKNOWN"
    readonly property bool hasLeftEye: iapController ? iapController.hasLeftEye : false
    readonly property bool hasRightEye: iapController ? iapController.hasRightEye : false
    readonly property rect leftEyeBox: iapController ? iapController.leftEyeBox : Qt.rect(0.24, 0.42, 0.16, 0.08)
    readonly property rect rightEyeBox: iapController ? iapController.rightEyeBox : Qt.rect(0.60, 0.42, 0.16, 0.08)
    readonly property bool strangerAlert: iapController ? iapController.strangerAlert : false
    readonly property int memorySamples: iapController ? iapController.memorySamples : 0
    readonly property string statusHint: iapController ? iapController.statusHint : "Hazır"

    color: bgComfort

    function badgeColor(dec) {
        if (dec === "USER") return accentSage
        if (dec === "STRANGER") return alertSoftRed
        return textSecondary
    }

    header: ToolBar {
        background: Rectangle {
            color: surfaceComfort
            border.color: borderSubtle
            border.width: 1
        }
        RowLayout {
            anchors.fill: parent
            anchors.leftMargin: 16
            anchors.rightMargin: 16

            Label {
                text: "◎ RGB PROTOTİP"
                color: accentSage
                font.pixelSize: 15
                font.bold: true
            }

            Item { Layout.fillWidth: true }

            // Home / Public switch
            RowLayout {
                spacing: 6
                Button {
                    text: "Ev"
                    implicitHeight: 30
                    onClicked: if (iapController) iapController.environmentMode = "HOME"
                    background: Rectangle {
                        radius: 8
                        color: root.envMode === "HOME" ? accentSage : surfaceElevated
                    }
                    contentItem: Label {
                        text: parent.text
                        color: root.envMode === "HOME" ? "#111417" : textPrimary
                        font.pixelSize: 13
                        font.bold: true
                        horizontalAlignment: Text.AlignHCenter
                        verticalAlignment: Text.AlignVCenter
                    }
                }
                Button {
                    text: "Toplum"
                    implicitHeight: 30
                    onClicked: if (iapController) iapController.environmentMode = "PUBLIC"
                    background: Rectangle {
                        radius: 8
                        color: root.envMode === "PUBLIC" ? accentSlate : surfaceElevated
                    }
                    contentItem: Label {
                        text: parent.text
                        color: root.envMode === "PUBLIC" ? "#111417" : textPrimary
                        font.pixelSize: 13
                        font.bold: true
                        horizontalAlignment: Text.AlignHCenter
                        verticalAlignment: Text.AlignVCenter
                    }
                }
            }
        }
    }

    ColumnLayout {
        anchors.fill: parent
        anchors.margins: 16
        spacing: 12

        // Camera viewfinder + per-eye bounding boxes & labels
        Rectangle {
            id: previewArea
            Layout.fillWidth: true
            Layout.fillHeight: true
            radius: 20
            color: surfaceComfort
            border.color: root.strangerAlert ? alertSoftRed : borderSubtle
            border.width: root.strangerAlert ? 2 : 1

            Label {
                anchors.centerIn: parent
                visible: !root.cameraGranted
                text: "Ön kamera izni bekleniyor..."
                color: textSecondary
                font.pixelSize: 15
            }

            Label {
                anchors.centerIn: parent
                visible: root.cameraGranted
                text: "RGB Ön Kamera Akışı (" + root.powerState + " • Bellek: " + root.memorySamples + ")"
                color: textSecondary
                font.pixelSize: 14
            }

            // Left Eye Box + Label
            Rectangle {
                visible: root.cameraGranted && root.hasLeftEye
                x: root.leftEyeBox.x * previewArea.width
                y: root.leftEyeBox.y * previewArea.height
                width: Math.max(44, root.leftEyeBox.width * previewArea.width)
                height: Math.max(32, root.leftEyeBox.height * previewArea.height)
                color: "transparent"
                border.color: badgeColor(root.leftDecision)
                border.width: 2
                radius: 4

                Rectangle {
                    anchors.bottom: parent.top
                    anchors.left: parent.left
                    anchors.bottomMargin: 2
                    radius: 4
                    color: "#E0141619"
                    implicitWidth: leftTag.implicitWidth + 10
                    implicitHeight: 20

                    Label {
                        id: leftTag
                        anchors.centerIn: parent
                        text: root.leftDecision.toLowerCase()
                        color: badgeColor(root.leftDecision)
                        font.pixelSize: 11
                        font.bold: true
                    }
                }
            }

            // Right Eye Box + Label
            Rectangle {
                visible: root.cameraGranted && root.hasRightEye
                x: root.rightEyeBox.x * previewArea.width
                y: root.rightEyeBox.y * previewArea.height
                width: Math.max(44, root.rightEyeBox.width * previewArea.width)
                height: Math.max(32, root.rightEyeBox.height * previewArea.height)
                color: "transparent"
                border.color: badgeColor(root.rightDecision)
                border.width: 2
                radius: 4

                Rectangle {
                    anchors.bottom: parent.top
                    anchors.left: parent.left
                    anchors.bottomMargin: 2
                    radius: 4
                    color: "#E0141619"
                    implicitWidth: rightTag.implicitWidth + 10
                    implicitHeight: 20

                    Label {
                        id: rightTag
                        anchors.centerIn: parent
                        text: root.rightDecision.toLowerCase()
                        color: badgeColor(root.rightDecision)
                        font.pixelSize: 11
                        font.bold: true
                    }
                }
            }
        }

        // Status bar
        Rectangle {
            Layout.fillWidth: true
            radius: 14
            color: surfaceElevated
            border.color: root.strangerAlert ? alertSoftRed : borderSubtle
            implicitHeight: statusCol.implicitHeight + 20

            ColumnLayout {
                id: statusCol
                anchors.left: parent.left
                anchors.right: parent.right
                anchors.top: parent.top
                anchors.margins: 10
                spacing: 4

                RowLayout {
                    Layout.fillWidth: true
                    Label {
                        text: "Genel: " + root.overallDecision.toLowerCase()
                        color: badgeColor(root.overallDecision)
                        font.pixelSize: 15
                        font.bold: true
                    }
                    Item { Layout.fillWidth: true }
                    Label {
                        text: root.envMode === "HOME" ? "Ev (Derin Hafıza)" : "Toplum (Hızlı Koruma)"
                        color: textSecondary
                        font.pixelSize: 13
                    }
                }

                Label {
                    text: root.statusHint
                    color: textPrimary
                    font.pixelSize: 13
                    wrapMode: Text.WordWrap
                    Layout.fillWidth: true
                }
            }
        }

        // Action row: Camera permission / Initial enrollment / Reset
        RowLayout {
            Layout.fillWidth: true
            spacing: 10

            Button {
                visible: !root.cameraGranted
                text: "Kamera İzni Ver ve Aç"
                Layout.fillWidth: true
                Layout.preferredHeight: 46
                onClicked: if (iapController) iapController.requestCameraPermission()
            }

            Button {
                visible: root.cameraGranted && !root.enrolled
                text: "İlk Göz Kaydını Al"
                Layout.fillWidth: true
                Layout.preferredHeight: 46
                onClicked: {
                    if (iapController) {
                        iapController.enrollCurrentEye([0.25, 0.50, 0.75, 0.40])
                    }
                }
            }

            Button {
                visible: root.enrolled
                text: "Kaydı Sıfırla"
                Layout.fillWidth: true
                Layout.preferredHeight: 46
                onClicked: if (iapController) iapController.resetEnrollment()
            }
        }
    }
}
