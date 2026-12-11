import QtQuick
import QtQuick.Controls
import QtQuick.Layouts

ApplicationWindow {
    id: root
    width: 412
    height: 915
    visible: true
    title: "Iris Privacy"

    readonly property color bgComfort: "#141619"
    readonly property color surfaceComfort: "#1C2026"
    readonly property color surfaceElevated: "#252A33"
    readonly property color borderSubtle: "#323946"
    readonly property color textPrimary: "#E3E6EC"
    readonly property color textSecondary: "#A4ADBA"
    readonly property color accentSage: "#8FB3A9"
    readonly property color accentSlate: "#9BB4D8"
    readonly property color warnAmber: "#D9A76A"
    readonly property color alertSoftRed: "#D47A7A"

    readonly property bool enrolled: iapController ? iapController.enrolled : false
    readonly property string irisId: iapController ? iapController.irisId : ""
    readonly property string powerState: iapController ? iapController.powerState : "IDLE"
    readonly property string identityDecision: iapController ? iapController.identityDecision : "UNKNOWN"
    readonly property int irisPointsCount: iapController ? iapController.irisPointsCount : 0
    readonly property real qualityScore: iapController ? iapController.qualityScore : 0.0
    readonly property string statusHint: iapController ? iapController.statusHint : "Kamera hazırlanıyor..."
    readonly property bool alertActive: iapController ? iapController.alertActive : false

    property int currentTab: 0

    color: bgComfort

    header: ToolBar {
        background: Rectangle {
            color: surfaceComfort
            border.color: borderSubtle
            border.width: 1
        }

        RowLayout {
            anchors.fill: parent
            anchors.leftMargin: 18
            anchors.rightMargin: 18

            Label {
                text: "◎  IRIS PRIVACY"
                color: accentSage
                font.pixelSize: 16
                font.bold: true
                font.letterSpacing: 1.2
            }

            Item { Layout.fillWidth: true }

            Rectangle {
                radius: 12
                color: surfaceElevated
                border.color: borderSubtle
                border.width: 1
                implicitWidth: stateLabel.implicitWidth + 20
                implicitHeight: 28

                Label {
                    id: stateLabel
                    anchors.centerIn: parent
                    text: root.powerState
                    color: root.powerState === "VERIFY" ? root.accentSlate : root.textSecondary
                    font.pixelSize: 12
                    font.bold: true
                }
            }
        }
    }

    StackLayout {
        id: mainStack
        anchors.fill: parent
        anchors.margins: 18
        currentIndex: !root.enrolled ? 0 : (root.currentTab === 0 ? 1 : 2)

        ScrollView {
            contentWidth: availableWidth

            ColumnLayout {
                width: parent.width
                spacing: 16

                Label {
                    text: "Yerel Iris ID Kaydı"
                    color: textPrimary
                    font.pixelSize: 24
                    font.bold: true
                }

                Label {
                    text: "Gözlerini yormayan yumuşak rehber çerçeveye hizala. Tüm işleme cihaz içinde kalır."
                    color: textSecondary
                    font.pixelSize: 15
                    wrapMode: Text.WordWrap
                    Layout.fillWidth: true
                }

                Rectangle {
                    Layout.fillWidth: true
                    Layout.preferredHeight: 330
                    radius: 22
                    color: surfaceComfort
                    border.color: borderSubtle
                    border.width: 1

                    Label {
                        anchors.centerIn: parent
                        text: "Ön Kamera Akışı (Y -> C++ / Rust)"
                        color: textSecondary
                        font.pixelSize: 15
                    }

                    Rectangle {
                        width: 220
                        height: 86
                        radius: 43
                        color: "transparent"
                        border.color: root.qualityScore >= 0.45 ? accentSage : warnAmber
                        border.width: 2
                        anchors.centerIn: parent
                    }

                    Rectangle {
                        anchors.left: parent.left
                        anchors.right: parent.right
                        anchors.bottom: parent.bottom
                        anchors.margins: 12
                        radius: 14
                        color: "#D9141619"
                        height: 64

                        RowLayout {
                            anchors.fill: parent
                            anchors.leftMargin: 14
                            anchors.rightMargin: 14

                            ColumnLayout {
                                spacing: 2
                                Label {
                                    text: root.statusHint
                                    color: textPrimary
                                    font.pixelSize: 13
                                }
                                Label {
                                    text: "İris noktası: " + root.irisPointsCount + "/2  •  Kalite: " + Math.round(root.qualityScore * 100) + "%"
                                    color: accentSage
                                    font.pixelSize: 12
                                    font.bold: true
                                }
                            }
                        }
                    }
                }

                Button {
                    text: "Iris ID Oluştur"
                    enabled: root.qualityScore >= 0.45 && root.irisPointsCount >= 1
                    Layout.fillWidth: true
                    Layout.preferredHeight: 50
                    onClicked: {
                        if (iapController) {
                            iapController.createProfile()
                            root.currentTab = 0
                        }
                    }

                    background: Rectangle {
                        radius: 14
                        color: parent.enabled ? accentSage : surfaceElevated
                        border.color: borderSubtle
                    }
                    contentItem: Label {
                        text: parent.text
                        color: parent.enabled ? "#111417" : textSecondary
                        font.pixelSize: 16
                        font.bold: true
                        horizontalAlignment: Text.AlignHCenter
                        verticalAlignment: Text.AlignVCenter
                    }
                }
            }
        }

        ScrollView {
            contentWidth: availableWidth

            ColumnLayout {
                width: parent.width
                spacing: 14

                Label {
                    text: "Kontrol Merkezi"
                    color: textPrimary
                    font.pixelSize: 24
                    font.bold: true
                }

                Rectangle {
                    Layout.fillWidth: true
                    radius: 18
                    color: surfaceComfort
                    border.color: borderSubtle
                    border.width: 1
                    implicitHeight: profileCol.implicitHeight + 32

                    ColumnLayout {
                        id: profileCol
                        anchors.left: parent.left
                        anchors.right: parent.right
                        anchors.top: parent.top
                        anchors.margins: 16
                        spacing: 6

                        Label {
                            text: "AKTİF PROFİL"
                            color: accentSage
                            font.pixelSize: 12
                            font.bold: true
                        }
                        Label {
                            text: root.irisId.length > 0 ? root.irisId : "Profil oluşturulmadı"
                            color: textPrimary
                            font.pixelSize: 20
                            font.bold: true
                        }
                        Label {
                            text: "Anahtarlar Android Keystore içinde tutulur; ham görüntü diske yazılmaz."
                            color: textSecondary
                            font.pixelSize: 14
                            wrapMode: Text.WordWrap
                            Layout.fillWidth: true
                        }
                    }
                }

                Rectangle {
                    Layout.fillWidth: true
                    radius: 18
                    color: surfaceComfort
                    border.color: borderSubtle
                    border.width: 1
                    implicitHeight: powerCol.implicitHeight + 32

                    ColumnLayout {
                        id: powerCol
                        anchors.left: parent.left
                        anchors.right: parent.right
                        anchors.top: parent.top
                        anchors.margins: 16
                        spacing: 6

                        Label {
                            text: "GÜÇ VE TEPKİ MODU"
                            color: accentSlate
                            font.pixelSize: 12
                            font.bold: true
                        }
                        Label {
                            text: "Durum: " + root.powerState + "  •  Son Karar: " + root.identityDecision
                            color: textPrimary
                            font.pixelSize: 16
                            font.bold: true
                        }
                        Label {
                            text: "Hareketsizlikte düşük örnekleme (IDLE/WATCH), doğrulamada hızlı pencere (VERIFY) ve ardından bekleme (COOLDOWN) uygulanır."
                            color: textSecondary
                            font.pixelSize: 14
                            wrapMode: Text.WordWrap
                            Layout.fillWidth: true
                        }
                    }
                }

                Button {
                    text: "Kaydı Sıfırla"
                    Layout.fillWidth: true
                    Layout.preferredHeight: 48
                    onClicked: {
                        if (iapController) {
                            iapController.resetProfile()
                            root.currentTab = 0
                        }
                    }

                    background: Rectangle {
                        radius: 14
                        color: surfaceElevated
                        border.color: borderSubtle
                        border.width: 1
                    }
                    contentItem: Label {
                        text: parent.text
                        color: textPrimary
                        font.pixelSize: 15
                        horizontalAlignment: Text.AlignHCenter
                        verticalAlignment: Text.AlignVCenter
                    }
                }
            }
        }

        ColumnLayout {
            spacing: 14

            Rectangle {
                Layout.fillWidth: true
                Layout.fillHeight: true
                radius: 22
                color: surfaceComfort
                border.color: (root.alertActive || root.identityDecision === "STRANGER") ? alertSoftRed : borderSubtle
                border.width: (root.alertActive || root.identityDecision === "STRANGER") ? 2 : 1

                Label {
                    anchors.centerIn: parent
                    text: "Canlı İzleme Alanı"
                    color: textSecondary
                    font.pixelSize: 16
                }

                Rectangle {
                    anchors.left: parent.left
                    anchors.right: parent.right
                    anchors.bottom: parent.bottom
                    anchors.margins: 14
                    radius: 16
                    color: "#E6141619"
                    border.color: borderSubtle
                    border.width: 1
                    implicitHeight: decisionCol.implicitHeight + 28

                    ColumnLayout {
                        id: decisionCol
                        anchors.left: parent.left
                        anchors.right: parent.right
                        anchors.top: parent.top
                        anchors.margins: 14
                        spacing: 6

                        RowLayout {
                            Layout.fillWidth: true

                            ColumnLayout {
                                spacing: 2
                                Label {
                                    text: "KİMLİK KARARI"
                                    color: accentSlate
                                    font.pixelSize: 12
                                    font.bold: true
                                }
                                Label {
                                    text: root.identityDecision
                                    color: root.identityDecision === "USER" ? accentSage
                                         : root.identityDecision === "STRANGER" ? alertSoftRed
                                         : textPrimary
                                    font.pixelSize: 24
                                    font.bold: true
                                }
                            }

                            Item { Layout.fillWidth: true }

                            Label {
                                text: root.irisPointsCount + "/2 göz"
                                color: textSecondary
                                font.pixelSize: 14
                            }
                        }

                        Label {
                            text: root.statusHint
                            color: textSecondary
                            font.pixelSize: 14
                            wrapMode: Text.WordWrap
                            Layout.fillWidth: true
                        }
                    }
                }
            }
        }
    }

    footer: TabBar {
        id: bottomTabs
        visible: root.enrolled
        currentIndex: root.currentTab
        onCurrentIndexChanged: root.currentTab = currentIndex

        background: Rectangle {
            color: surfaceComfort
            border.color: borderSubtle
            border.width: 1
        }

        TabButton {
            text: "⌂  Menü"
            contentItem: Label {
                text: parent.text
                color: parent.checked ? accentSage : textSecondary
                font.pixelSize: 15
                font.bold: parent.checked
                horizontalAlignment: Text.AlignHCenter
                verticalAlignment: Text.AlignVCenter
            }
        }

        TabButton {
            text: "◎  Test"
            contentItem: Label {
                text: parent.text
                color: parent.checked ? accentSage : textSecondary
                font.pixelSize: 15
                font.bold: parent.checked
                horizontalAlignment: Text.AlignHCenter
                verticalAlignment: Text.AlignVCenter
            }
        }
    }
}
