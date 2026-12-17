import json
import xml.etree.ElementTree as ET

import pytest

from xray_import import (
    ImportRequest,
    Part,
    XrayImportError,
    build_body,
    encode_multipart,
    execution_info,
    merge_junit,
)


def test_merges_testsuite_and_testsuites_roots_into_one_document(write_file):
    single = write_file("a.xml", '<testsuite name="a"><testcase name="t1"/></testsuite>')
    many = write_file(
        "b.xml",
        '<testsuites><testsuite name="b"/><testsuite name="c"><testcase name="t2"/></testsuite>'
        "</testsuites>",
    )

    root = ET.fromstring(merge_junit([single, many]))

    assert root.tag == "testsuites"
    assert [suite.get("name") for suite in root] == ["a", "b", "c"]
    assert len(root.findall(".//testcase")) == 2


def test_keeps_test_properties_when_merging(write_file):
    report = write_file(
        "a.xml",
        '<testsuite><testcase name="t"><properties>'
        '<property name="requirements" value="RIA-54"/></properties></testcase></testsuite>',
    )

    merged = merge_junit([report]).decode()

    assert '<property name="requirements" value="RIA-54" />' in merged


def test_rejects_a_report_that_is_not_junit(write_file):
    report = write_file("a.xml", "<html/>")

    with pytest.raises(XrayImportError, match="not a JUnit report"):
        merge_junit([report])


def test_rejects_a_report_that_is_not_xml(write_file):
    report = write_file("a.xml", "not xml")

    with pytest.raises(XrayImportError, match="a.xml"):
        merge_junit([report])


def test_adds_the_label_and_test_plan_without_changing_the_given_info():
    info = {"fields": {"summary": "s", "labels": ["ci-dev"]}}

    result = execution_info(info, "RIA", "RIA-1105", "ci-run-7-backend")

    assert result["fields"]["labels"] == ["ci-dev", "ci-run-7-backend"]
    assert result["fields"]["project"] == {"key": "RIA"}
    assert result["fields"]["issuetype"] == {"name": "Test Execution"}
    assert result["xrayFields"] == {"testPlanKey": "RIA-1105"}
    assert info == {"fields": {"summary": "s", "labels": ["ci-dev"]}}


def test_does_not_repeat_a_label_already_in_the_info():
    info = {"fields": {"labels": ["ci-run-7-backend"]}}

    result = execution_info(info, "RIA", "RIA-1105", "ci-run-7-backend")

    assert result["fields"]["labels"] == ["ci-run-7-backend"]


def test_encodes_each_part_with_its_name_file_and_type():
    parts = [
        Part("info", "info.json", "application/json", json.dumps({"a": 1}).encode()),
        Part("results", "results.xml", "application/xml", b"<testsuites/>"),
    ]

    body, content_type = encode_multipart(parts, "XYZ")

    assert content_type == "multipart/form-data; boundary=XYZ"
    assert body == (
        b"--XYZ\r\n"
        b'Content-Disposition: form-data; name="info"; filename="info.json"\r\n'
        b"Content-Type: application/json\r\n\r\n"
        b'{"a": 1}\r\n'
        b"--XYZ\r\n"
        b'Content-Disposition: form-data; name="results"; filename="results.xml"\r\n'
        b"Content-Type: application/xml\r\n\r\n"
        b"<testsuites/>\r\n"
        b"--XYZ--\r\n"
    )


def cucumber_request(paths: list[str]) -> ImportRequest:
    return ImportRequest("cucumber", tuple(paths), {}, "RIA", "RIA-1105", "ci-run-7-cucumber")


def test_merges_the_features_of_several_cucumber_reports(write_file):
    first = write_file("a.json", '[{"name": "one"}]')
    second = write_file("b.json", '[{"name": "two"}]')

    body, _ = build_body(cucumber_request([first, second]))

    assert b'[{"name": "one"}, {"name": "two"}]' in body


def test_rejects_a_cucumber_report_that_is_not_json(write_file):
    report = write_file("a.json", "{")

    with pytest.raises(XrayImportError, match="a.json is not valid JSON"):
        build_body(cucumber_request([report]))


def test_rejects_a_cucumber_report_that_is_not_a_list(write_file):
    report = write_file("a.json", "{}")

    with pytest.raises(XrayImportError, match="not a Cucumber JSON report"):
        build_body(cucumber_request([report]))
