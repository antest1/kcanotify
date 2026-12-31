## 개인정보처리방침

**Updated: 2026.12.29** (스니퍼 진단 기록, kcrdb 플러그인 항목 추가)

1. **스니퍼에서의 정보 수집 범위** 시제 깡들리티(이하 깡들리티)에서는 칸코레 플레이 시 발생하는 정보 외의 사용자 정보(기기 정보 및 비밀번호 등의 계정 정보 등)를 저장하거나 어플리케이션 기능의 이외의 목적으로 활용하지 않습니다.

2. **VPN의 사용** 깡들리티의 전투 예보나 임무 번역 등의 기능 동작을 위해서는 인터넷 트래픽을 캡쳐하여야 하기 때문에 VPN 서비스를 내부적으로 사용합니다. 안드로이드 시스템의 한계 상 루팅되지 않은 장치에서의 특정 어플리케이션의 트래픽을 캡쳐하는 것은 불가능하기 때문에, 깡들리티에서는 전체 트래픽을 라우팅하되 칸코레 플레이 데이터와 관련된 데이터만을 가져오는 방식을 사용합니다.

3. **깡들리티 기능** 깡들리티는 통신내용을 변경하거나 DMM 및 칸코레의 서버에 정보를 전송하는 기능(매크로 및 치트행위)등 게임 플레이에 영향을 미치는 기능은 일체 제공하지 않습니다.

4. **사용자 통계 및 오류 로그 처리** 깡들리티의 문제를 진단하고 해결하기 위하여, 사용자 기기 및 사용 현황 데이터와 오류 보고서를 수집 및 저장합니다. 개인 계정을 특정할 수 있는 정보는 수집되지 않습니다.

5. **스니퍼 진단 기록** 스니퍼가 제대로 동작하지 않을 때 원인을 찾기 위해, 깡들리티는 스니퍼의 동작 기록(켜지고 꺼진 시각과 원인, 단계별 처리 건수, 오류 내용)을 **기기 안에만** 저장합니다. 이 기록은 **자동으로 전송되지 않습니다.** 사용자가 '스니퍼 상태' 화면에서 [개발자에게 보내기]를 직접 눌러 메일이나 다른 앱으로 보낼 때에만 기기 밖으로 나갑니다. 보내는 내용에는 앱 버전, 안드로이드 버전, 기기 모델, 스니퍼와 관련된 설정 상태(예: 개인 DNS 사용 여부), 접속한 게임 서버의 구분 이름(예: w05o), 게임 통신의 종류(API 경로)와 시각이 포함됩니다. 계정 정보(토큰), 게임 통신의 내용, 서버 IP 주소는 포함되지 않습니다. 보내기 전에 화면에서 요약을 확인할 수 있습니다.
4항의 오류 보고서에는 스니퍼의 상태를 나타내는 코드(예: 꺼진 원인의 종류)가 함께 포함될 수 있습니다. 위 진단 기록의 내용, 서버 주소, 게임 통신의 내용은 여기에 들어가지 않습니다.

6. **poi-statistics 플러그인** 깡들리티에 포함되어 있는 poi-statistics 플러그인은 사용자가 설정에서 활성화한 경우에만 데이터를 전송합니다. 전송되는 데이터는 OpenDB ReportAPI에서 요구되는 (1) 장비 개발 (2) 칸무스 건조 (3) 해역 드랍 결과 와 관련된 정보입니다.
poi-statistics에서의 정보 처리 방침 및 통계 데이터의 사용에 관한 문의는 해당 사이트 (https://db.kcwiki.org/) 의 관리자에게 문의하시기 바랍니다.

7. **kcrdb 플러그인** 깡들리티에 포함되어 있는 kcrdb 플러그인은 사용자가 설정에서 활성화한 경우에만 데이터를 전송합니다. 전송되는 데이터는 kcrdb에서 요구되는 (1) 임무 목록 및 임무 보상 (2) 개수 공창의 개수 목록, 필요 자재 및 개수 결과 (3) 이벤트 해역 보상 과 관련된 정보이며, 1함대 기함과 2번함의 종류, 장비의 종류와 개수 단계, 앱 이름과 버전이 함께 전송됩니다. 제독 ID, 닉네임, 보유 함선 및 장비의 ID, 보유 자원은 전송되지 않습니다.
kcrdb에서의 정보 처리 방침 및 데이터의 사용에 관한 문의는 해당 사이트 (https://kcrdb.hitomaru.dev/) 의 관리자에게 문의하시기 바랍니다.

8. **처리방침의 변경** 개인 정보와 관련하여 중요한 업데이트가 있는 경우에는 Github의 Release나 README를 통해 사용자에게 알립니다. (https://github.com/antest1/kcanotify)

9. **문의 관련** 만약 개인정보 처리 정책와 관련하여 문의사항이 있는 경우에는 개발자에게 연락 바랍니다.

antest1, E-mail: kcanotify@gmail.com

<hr/>

## Privacy Policy

**Updated: 2026.12.29** (add the sniffer diagnostics log and the kcrdb plugin)

1. **Traffic Collection Range of Sniffer** Kcanotify captures kancolle's traffics for Kcanotify features when you playing kancolle, and DOES NOT collect or use personal information like device information, account information(like password).

2. **Explanation for VPN Usage** Kcanotify uses local VPN service to capture internet traffic for its functionality(like battle prediction and quest translation, etc.). Since unrooted android devices can not capture traffic for specific application, Kcanotify routes all internet traffics and filter it to use only kancolle gameplay data.

3. **Kcanotify Functionality** Kcanotify does not modify any incoming/outcoming packet when communicate with kancolle/DMM server, and it does not provide any cheat or macro tools that affects gameplay.

4. **Processing User Statistics and Error Log** To figure out and resolve the crucial issue, Kcanotify collects user device and usage data or error reports. Kcanotify does not collect information that can be used to specify the user profile.

5. **Sniffer Diagnostics Log** To find out why the sniffer is not working, Kcanotify keeps a log of the sniffer's activity (when and why it started or stopped, how many packets each step handled, and errors) **only on your device**. This log is **never sent automatically.** It leaves your device only when you tap [Send to the developer] on the "Sniffer status" screen and send it yourself by email or another app. What you send includes the app version, Android version, device model, the state of settings related to the sniffer (e.g. whether private DNS is on), the label of the game server you connected to (e.g. w05o), and the kinds (API paths) and times of game requests. It does not include account information (tokens), the contents of game traffic, or server IP addresses. You can read the summary on the screen before sending it.
The error reports in section 4 may also include codes for the sniffer's state (e.g. the kind of reason it stopped). They do not include the diagnostics log, server addresses, or the contents of game traffic.

6. **poi-statistics Plugin** poi-statistics Plugin in Kcanotify only sends statistics when user activates its functionality in the Settings. Data related with (1) Equipment Development (2) Ship Construction (3) Ship Drop Result, which is required by report API.
About private policy and statistics usage in poi-statistics, contact to the administrator of the site. (https://db.kcwiki.org/)

7. **kcrdb Plugin** kcrdb Plugin in Kcanotify only sends data when user activates its functionality in the Settings. Data related with (1) Quest List and Quest Rewards (2) Akashi Improvement List, Costs and Results (3) Event Map Rewards, which is required by kcrdb, are sent with the kinds of the flagship and second ship of the first fleet, the kinds and improvement levels of equipment, and the app name and version. Admiral ID, nickname, IDs of owned ships and equipment, and owned resources are not sent.
About private policy and data usage in kcrdb, contact to the administrator of the site. (https://kcrdb.hitomaru.dev/)

8. **Notification of Policy Changes** Important updates about user privacy will be noticed to user by Release Log or README in Github. (https://github.com/antest1/kcanotify)

9. **Questions** If there are any concerns or questions about the private policy, feel free to contact to developer.

antest1(IE10), E-mail: kcanotify@gmail.com
