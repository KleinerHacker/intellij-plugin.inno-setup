# [Languages]

[:octicons-link-external-16: Inno Setup 참조](https://jrsoftware.org/ishelp/index.php?topic=languagessection){ .md-button
.md-button--primary }

`[Languages]` 섹션은 설치 프로그램에서 사용 가능한 모든 언어를 선언합니다. 각 항목은 마법사 UI의 번역된 문자열을 제공하는 ISL 메시지 파일을 가리킵니다. 목록의 첫 번째 항목이 기본 언어가 됩니다.
여기에 정의된 언어는 다른 섹션의 `Languages` 공통 매개변수를 통해 참조하여 항목을 특정 로케일로 제한할 수 있습니다.

---

## Name

`string` · **필수**

내부 언어 식별자(예: `english`, `german`). 다른 섹션의 `Languages` 매개변수에서 참조됩니다.

---

## MessagesFile

`string` · **필수**

ISL 메시지 파일 경로. 내장 영어 메시지에는 `compiler:Default.isl`, 번들된 번역 중 하나에는 `compiler:Languages\German.isl`을 사용합니다.

프로젝트를 신뢰하지 않는 동안(**안전 모드**)에는 프로젝트 자체가 해당 공유에 있는 경우를 제외하고 네트워크 공유의 경로를 확인하지 않습니다.
또한 환경 변수(`{%NAME}`)와 디렉터리 상수는 신뢰하는 프로젝트에서도 확인을 위해 외부 네트워크 공유 경로에 삽입되지 않습니다. 두 규칙 모두
`[Files]`의 `Source`와 같은 다른 모든 파일 및 디렉터리 매개변수에도 적용됩니다.
